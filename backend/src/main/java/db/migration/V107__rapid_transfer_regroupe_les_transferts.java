package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import tg.parcauto.api.agence.catalogue.LogosParDefaut;

import java.sql.PreparedStatement;
import java.sql.Statement;

/**
 * Revient a un seul service « Rapid Transfer » : Western Union, MoneyGram, Ria
 * et KORI, devenus des services a part (chacun son float), redeviennent des
 * reseaux de Rapid Transfer, avec un float commun par agence. Chaque reseau
 * garde ses baremes ; transactions, ecritures et versements sont rattaches au
 * service commun et a leur reseau. Les floats d'une meme agence sont fusionnes
 * (soldes additionnes, lignes du registre reprises dans l'ordre).
 */
public class V107__rapid_transfer_regroupe_les_transferts extends BaseJavaMigration {

    private static final String FUSION = """
            DO $$
            DECLARE
                codes   TEXT[] := ARRAY['WESTERN_UNION', 'MONEYGRAM', 'RIA', 'KORI'];
                e       RECORD;
                s       RECORD;
                t       RECORD;
                o       RECORD;
                cl      RECORD;
                rr      RECORD;
                rt      BIGINT;
                rx      BIGINT;
                res     BIGINT;
                nt      BIGINT;
                k       BIGINT;
                kl      BIGINT;
                regle   BOOLEAN := false;
            BEGIN
                FOR e IN SELECT DISTINCT entreprise_id FROM agc_service WHERE code = ANY (codes) LOOP
                    SELECT id INTO rt FROM agc_service WHERE entreprise_id = e.entreprise_id AND code = 'RAPID_TRANSFER';
                    IF rt IS NULL THEN
                        INSERT INTO agc_service (entreprise_id, code, nom, categorie, ordre, actif, commission_differee,
                                                 cree_le, cree_par, version)
                        SELECT e.entreprise_id, 'RAPID_TRANSFER', 'Rapid Transfer', 'Transfert d''argent', MIN(ordre),
                               BOOL_OR(actif), BOOL_OR(commission_differee), now(), 'migration', 0
                        FROM agc_service WHERE entreprise_id = e.entreprise_id AND code = ANY (codes)
                        RETURNING id INTO rt;
                    ELSE
                        -- Rapid Transfer desactive lors de l'eclatement : actif de nouveau si un transfert l'etait.
                        UPDATE agc_service SET actif = actif OR EXISTS (SELECT 1 FROM agc_service x
                               WHERE x.entreprise_id = e.entreprise_id AND x.code = ANY (codes) AND x.actif)
                        WHERE id = rt;
                    END IF;

                    FOR s IN SELECT * FROM agc_service WHERE entreprise_id = e.entreprise_id AND code = ANY (codes)
                             ORDER BY ordre, id LOOP
                        -- Le service devient un reseau de Rapid Transfer.
                        SELECT id INTO res FROM agc_reseau WHERE service_id = rt AND code = s.code;
                        IF res IS NULL THEN
                            INSERT INTO agc_reseau (entreprise_id, service_id, code, nom, ordre, actif, logo,
                                                    cree_le, cree_par, version)
                            VALUES (e.entreprise_id, rt, s.code, s.nom, s.ordre, s.actif, s.logo, now(), 'migration', 0)
                            RETURNING id INTO res;
                        ELSE
                            UPDATE agc_reseau SET actif = actif OR s.actif,
                                   logo = COALESCE(NULLIF(logo, ''), s.logo) WHERE id = res;
                        END IF;

                        -- Reseaux ajoutes par l'administrateur au service detache : rattaches a Rapid
                        -- Transfer, ou fusionnes avec le reseau de meme code qui y existe deja.
                        FOR rr IN SELECT * FROM agc_reseau WHERE service_id = s.id ORDER BY id LOOP
                            SELECT id INTO rx FROM agc_reseau WHERE service_id = rt AND code = rr.code;
                            IF rx IS NULL THEN
                                UPDATE agc_reseau SET service_id = rt WHERE id = rr.id;
                            ELSE
                                UPDATE agc_reseau SET actif = actif OR rr.actif,
                                       logo = COALESCE(NULLIF(logo, ''), rr.logo) WHERE id = rx;
                                UPDATE agc_transaction SET reseau_id = rx WHERE reseau_id = rr.id;
                                UPDATE agc_bareme SET reseau_id = rx WHERE reseau_id = rr.id;
                                UPDATE agc_type_operation SET reseau_id = rx WHERE reseau_id = rr.id;
                                UPDATE agc_ligne_registre SET reseau_id = rx WHERE reseau_id = rr.id;
                                DELETE FROM agc_reseau WHERE id = rr.id;
                            END IF;
                        END LOOP;

                        -- Types d'operation : repris par code (Envoi, Paiement communs), les autres propres au reseau.
                        FOR t IN SELECT * FROM agc_type_operation WHERE service_id = s.id ORDER BY ordre, id LOOP
                            IF t.reseau_id IS NOT NULL THEN
                                -- Type deja propre a un reseau : il le garde, renomme si le code est pris.
                                UPDATE agc_type_operation SET service_id = rt,
                                       code = CASE WHEN EXISTS (SELECT 1 FROM agc_type_operation x
                                                                WHERE x.service_id = rt AND x.code = t.code)
                                                   THEN LEFT(t.code || '_' || s.code, 40) ELSE t.code END
                                WHERE id = t.id;
                                CONTINUE;
                            END IF;
                            SELECT id INTO nt FROM agc_type_operation
                            WHERE service_id = rt AND code = t.code AND (reseau_id IS NULL OR reseau_id = res)
                            ORDER BY reseau_id NULLS LAST LIMIT 1;
                            IF nt IS NULL THEN
                                IF EXISTS (SELECT 1 FROM agc_type_operation WHERE service_id = rt AND code = t.code) THEN
                                    UPDATE agc_type_operation SET service_id = rt, reseau_id = res,
                                           code = LEFT(t.code || '_' || s.code, 40) WHERE id = t.id;
                                ELSE
                                    UPDATE agc_type_operation SET service_id = rt,
                                           reseau_id = CASE WHEN t.code IN ('ENVOI', 'PAIEMENT') THEN NULL ELSE res END
                                    WHERE id = t.id;
                                END IF;
                            ELSE
                                UPDATE agc_type_operation SET actif = actif OR t.actif WHERE id = nt;
                                UPDATE agc_transaction SET type_operation_id = nt WHERE type_operation_id = t.id;
                                UPDATE agc_bareme SET type_operation_id = nt WHERE type_operation_id = t.id;
                                DELETE FROM agc_type_operation WHERE id = t.id;
                            END IF;
                        END LOOP;

                        UPDATE agc_transaction SET service_id = rt, reseau_id = COALESCE(reseau_id, res) WHERE service_id = s.id;
                        UPDATE agc_bareme SET service_id = rt, reseau_id = COALESCE(reseau_id, res) WHERE service_id = s.id;
                        UPDATE agc_versement_commission SET service_id = rt WHERE service_id = s.id;
                        UPDATE agc_ligne_registre SET service_id = rt, reseau_id = COALESCE(reseau_id, res)
                        WHERE service_id = s.id;

                        -- Floats (et comptes de recharge) : un seul par agence pour Rapid Transfer.
                        FOR o IN SELECT * FROM agc_compte WHERE service_id = s.id ORDER BY id LOOP
                            SELECT id INTO k FROM agc_compte
                            WHERE agence_id = o.agence_id AND type = o.type AND service_id = rt;
                            IF k IS NULL THEN
                                UPDATE agc_compte SET service_id = rt,
                                       libelle = CASE o.type WHEN 'FLOAT' THEN 'Float Rapid Transfer'
                                                             ELSE 'Recharge Rapid Transfer' END
                                WHERE id = o.id;
                            ELSE
                                -- Soldes successifs du compte fusionne : a chaque ligne du registre, somme des
                                -- derniers soldes connus des deux floats (leur solde de depart compris).
                                UPDATE agc_ligne_registre l SET solde_apres = x.cumul
                                FROM (WITH lignes AS (SELECT id, compte_id, montant, solde_apres FROM agc_ligne_registre
                                                      WHERE compte_id IN (k, o.id)),
                                           depart AS (SELECT c.id AS compte_id,
                                                             COALESCE((SELECT f.solde_apres - f.montant FROM lignes f
                                                                       WHERE f.compte_id = c.id ORDER BY f.id LIMIT 1),
                                                                      c.solde) AS solde
                                                      FROM agc_compte c WHERE c.id IN (k, o.id))
                                      SELECT l2.id, SUM(COALESCE((SELECT y.solde_apres FROM lignes y
                                                                  WHERE y.compte_id = d.compte_id AND y.id <= l2.id
                                                                  ORDER BY y.id DESC LIMIT 1), d.solde)) AS cumul
                                      FROM lignes l2 CROSS JOIN depart d GROUP BY l2.id) x
                                WHERE l.id = x.id AND l.solde_apres <> x.cumul;

                                -- Benefice reinvesti d'un de ces floats vers l'autre : apres fusion, source et
                                -- destination sont le meme compte. Ces apports passes restent tels quels (effet nul
                                -- sur le float commun) ; la regle reste verifiee pour les nouveaux apports.
                                IF EXISTS (SELECT 1 FROM agc_apport WHERE (compte_id = o.id AND compte_source_id = k)
                                                                       OR (compte_id = k AND compte_source_id = o.id)) THEN
                                    ALTER TABLE agc_apport DROP CONSTRAINT IF EXISTS ck_agc_apport_source;
                                    regle := true;
                                    UPDATE agc_apport SET compte_id = k, compte_source_id = k
                                    WHERE (compte_id = o.id AND compte_source_id = k) OR (compte_id = k AND compte_source_id = o.id);
                                END IF;

                                UPDATE agc_ligne_registre SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_apport SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_apport SET compte_source_id = k WHERE compte_source_id = o.id;
                                UPDATE agc_mouvement SET compte_source_id = k WHERE compte_source_id = o.id;
                                UPDATE agc_mouvement SET compte_destination_id = k WHERE compte_destination_id = o.id;
                                UPDATE agc_lot_carte SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_credit SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_depense SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_remboursement SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_session_caisse SET compte_id = k WHERE compte_id = o.id;
                                UPDATE agc_transaction SET compte_cash_id = k WHERE compte_cash_id = o.id;
                                UPDATE agc_vente_carte SET compte_cash_id = k WHERE compte_cash_id = o.id;
                                UPDATE agc_versement_commission SET compte_id = k WHERE compte_id = o.id;
                                FOR cl IN SELECT * FROM agc_cloture_ligne WHERE compte_id = o.id LOOP
                                    SELECT id INTO kl FROM agc_cloture_ligne
                                    WHERE cloture_id = cl.cloture_id AND compte_id = k LIMIT 1;
                                    IF kl IS NULL THEN
                                        UPDATE agc_cloture_ligne SET compte_id = k WHERE id = cl.id;
                                    ELSE
                                        UPDATE agc_cloture_ligne SET
                                            solde_theorique = solde_theorique + cl.solde_theorique,
                                            solde_reel = CASE WHEN solde_reel IS NULL AND cl.solde_reel IS NULL THEN NULL
                                                              ELSE COALESCE(solde_reel, 0) + COALESCE(cl.solde_reel, 0) END,
                                            ecart = CASE WHEN ecart IS NULL AND cl.ecart IS NULL THEN NULL
                                                         ELSE COALESCE(ecart, 0) + COALESCE(cl.ecart, 0) END
                                        WHERE id = kl;
                                        DELETE FROM agc_cloture_ligne WHERE id = cl.id;
                                    END IF;
                                END LOOP;
                                UPDATE agc_compte SET
                                    solde = solde + o.solde,
                                    fond_alloue = CASE WHEN fond_alloue IS NULL AND o.fond_alloue IS NULL THEN NULL
                                                       ELSE COALESCE(fond_alloue, 0) + COALESCE(o.fond_alloue, 0) END,
                                    decouvert_autorise = GREATEST(decouvert_autorise, o.decouvert_autorise),
                                    actif = actif OR o.actif
                                WHERE id = k;
                                DELETE FROM agc_compte WHERE id = o.id;
                            END IF;
                        END LOOP;

                        DELETE FROM agc_service WHERE id = s.id;
                    END LOOP;
                END LOOP;

                IF regle THEN
                    ALTER TABLE agc_apport ADD CONSTRAINT ck_agc_apport_source CHECK (
                        (source = 'APPORTEUR' AND apporteur_id IS NOT NULL AND compte_source_id IS NULL)
                        OR (source = 'BENEFICE' AND apporteur_id IS NULL AND compte_source_id IS NOT NULL
                            AND compte_source_id <> compte_id)) NOT VALID;
                END IF;
            END $$
            """;

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement st = context.getConnection().createStatement()) {
            // Le registre est protege contre toute modification : on ne fait ici que rattacher
            // ses lignes au service commun et, en cas de fusion, au float commun.
            st.execute("ALTER TABLE agc_ligne_registre DISABLE TRIGGER tg_agc_ligne_immuable");
            st.execute(FUSION);
            st.execute("ALTER TABLE agc_ligne_registre ENABLE TRIGGER tg_agc_ligne_immuable");
        }
        String logo = LogosParDefaut.logo("RAPID_TRANSFER");
        if (logo != null) {
            try (PreparedStatement ps = context.getConnection().prepareStatement(
                    "UPDATE agc_service SET logo = ? WHERE code = 'RAPID_TRANSFER' AND (logo IS NULL OR logo = '')")) {
                ps.setString(1, logo);
                ps.executeUpdate();
            }
        }
    }
}
