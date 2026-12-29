package tg.parcauto.api.marketplace.paiement;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.audit.EcritureJournal;
import tg.parcauto.api.common.audit.JournalActiviteService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Argent des commandes de la Marketplace payees en ligne : il arrive sur le compte PayGate de
 * Nova, qui le reverse aux entreprises a leur demande, commission deduite.
 * <ul>
 *   <li>une commande payee compte dans le solde de l'entreprise une fois livree / retiree ;
 *       avant, elle est « en attente » (elle peut encore etre annulee) ;</li>
 *   <li>une commande payee puis annulee sort du solde : Nova rembourse le client ;</li>
 *   <li>une seule demande de reversement ouverte a la fois par entreprise.</li>
 * </ul>
 * Les frais de PayGate restent a la charge de Nova.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReversementService {

    public enum Moyen { MOBILE_MONEY, VIREMENT }

    private static final String DEMANDE_EN_COURS =
            "Une demande de reversement est deja en cours : attendez son traitement ou annulez-la";

    private final JdbcTemplate jdbc;
    private final JournalActiviteService journal;

    public record Solde(BigDecimal disponible, BigDecimal enAttenteLivraison, BigDecimal demande, BigDecimal reverse,
                        BigDecimal commission, long aRembourser, BigDecimal scolarite, BigDecimal hotel) {
    }

    public record Reversement(Long id, Long entrepriseId, String entreprise, BigDecimal montant, String moyen,
                              String coordonnees, String statut, Instant demandeLe, String demandePar, Instant traiteLe,
                              String traitePar, String reference, String motif) {
    }

    public record CommandePayee(Long id, Long entrepriseId, String entreprise, String numero, Instant date,
                                String client, BigDecimal total, BigDecimal commission, BigDecimal net, String statut,
                                String statutPaiement, String reseau, String referencePaiement, Instant rembourseLe,
                                String referenceRemboursement) {
    }

    public record VueEntreprise(Solde solde, BigDecimal tauxCommission, List<Reversement> reversements,
                                List<CommandePayee> commandes) {
    }

    public record SoldeEntreprise(Long entrepriseId, String entreprise, Solde solde) {
    }

    /** Paiement PayGate de trop (double paiement, commande deja reglee en caisse) : rendu au client. */
    public record PaiementARembourser(String reference, Long entrepriseId, String entreprise, String commande,
                                      String client, BigDecimal montant, Instant date) {
    }

    public record VuePlateforme(BigDecimal tauxCommission, List<SoldeEntreprise> soldes, List<Reversement> demandes,
                                List<CommandePayee> aRembourser, List<PaiementARembourser> paiementsARembourser,
                                List<Reversement> historique) {
    }

    public record Demande(@NotNull @Positive BigDecimal montant, @NotNull Moyen moyen,
                          @NotBlank @Size(max = 150) String coordonnees) {
    }

    public record Traitement(@Size(max = 100) String reference, @Size(max = 255) String motif) {
    }

    public record Commission(@NotNull @DecimalMin("0") @DecimalMax("50") BigDecimal taux) {
    }

    // ------------------------------------------------------------------ cote entreprise

    @Transactional(readOnly = true)
    public VueEntreprise vueEntreprise(Long entrepriseId) {
        return new VueEntreprise(solde(entrepriseId), taux(),
                reversements("where r.entreprise_id = ? order by r.demande_le desc limit 200", entrepriseId),
                commandes("and c.entreprise_id = ? order by c.date_commande desc limit 200", entrepriseId));
    }

    public VueEntreprise demander(Long entrepriseId, Demande d) {
        // Verrou sur l'entreprise : deux demandes simultanees ne depassent pas le solde.
        jdbc.queryForObject("select id from entreprise where id = ? for update", Long.class, entrepriseId);
        Solde s = solde(entrepriseId);
        if (s.demande().signum() > 0) {
            throw new BusinessException(DEMANDE_EN_COURS);
        }
        if (d.montant().compareTo(s.disponible()) > 0) {
            throw new BusinessException("Montant superieur au solde disponible (" + s.disponible().toPlainString() + " F)");
        }
        if (d.montant().stripTrailingZeros().scale() > 0) {
            throw new BusinessException("Le montant se demande en francs entiers");
        }
        try {
            jdbc.update("""
                    insert into mkt_reversement (entreprise_id, montant, moyen, coordonnees, demande_par)
                    values (?, ?, ?, ?, ?)
                    """, entrepriseId, d.montant(), d.moyen().name(), d.coordonnees().trim(),
                    EcritureJournal.contexte().auteurNom());
        } catch (DuplicateKeyException e) {
            throw new BusinessException(DEMANDE_EN_COURS);
        }
        journal.administration(entrepriseId, "DEMANDE_REVERSEMENT", "Reversement", "Reversement Marketplace", null,
                "Demande de reversement de " + d.montant().toPlainString() + " F (" + d.moyen() + ", "
                        + d.coordonnees().trim() + ")", null, null);
        return vueEntreprise(entrepriseId);
    }

    public VueEntreprise annulerDemande(Long entrepriseId, Long id) {
        int n = jdbc.update("""
                update mkt_reversement set statut = 'ANNULEE', traite_le = now(), traite_par = ?
                where id = ? and entreprise_id = ? and statut = 'DEMANDE'
                """, EcritureJournal.contexte().auteurNom(), id, entrepriseId);
        if (n == 0) {
            throw new BusinessException("Cette demande n'est plus en attente");
        }
        return vueEntreprise(entrepriseId);
    }

    // ------------------------------------------------------------------ cote super-admin

    @Transactional(readOnly = true)
    public VuePlateforme vuePlateforme() {
        List<Long> entreprises = jdbc.queryForList("""
                select distinct entreprise_id from mkt_commande where payee_en_ligne
                union select distinct entreprise_id from mkt_reversement
                union select distinct entreprise_id from ecl_paiement_en_ligne where statut = 'PAYE'
                union select distinct entreprise_id from htl_reservation where acompte_paye_le is not null
                """, Long.class);
        Map<Long, String> noms = noms();
        List<SoldeEntreprise> soldes = entreprises.stream().sorted()
                .map(id -> new SoldeEntreprise(id, noms.get(id), solde(id))).toList();
        return new VuePlateforme(taux(), soldes,
                reversements("where r.statut = 'DEMANDE' order by r.demande_le", (Object[]) null),
                commandes("and c.statut = 'ANNULEE' and c.statut_paiement = 'PAYEE' order by c.date_commande", (Object[]) null),
                jdbc.query("""
                        select p.reference, p.entreprise_id, e.nom, c.numero, c.client_nom, p.montant, p.cree_le
                        from mkt_paiement_paygate p join mkt_commande c on c.id = p.commande_id
                        join entreprise e on e.id = p.entreprise_id
                        where p.a_rembourser and p.rembourse_le is null
                        union all
                        select r.paygate_identifiant, r.entreprise_id, e.nom, r.numero, r.client_nom, r.acompte_demande, r.cree_le
                        from htl_reservation r join entreprise e on e.id = r.entreprise_id
                        where r.a_rembourser and r.rembourse_le is null order by 7
                        """, (rs, i) -> new PaiementARembourser(rs.getString(1), rs.getLong(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getBigDecimal(6), instant(rs, 7))),
                reversements("where r.statut <> 'DEMANDE' order by r.demande_le desc limit 200", (Object[]) null));
    }

    public VuePlateforme commission(Commission c) {
        BigDecimal avant = taux();
        jdbc.update("update plateforme_parametres set marketplace_commission_taux = ?, modifie_le = now(), modifie_par = ? where id = 1",
                c.taux(), EcritureJournal.contexte().auteurNom());
        journal.plateforme("MODIFICATION", "ParametresPlateforme", "Commission Marketplace", 1L,
                "Commission sur les ventes en ligne : " + avant.toPlainString() + " % -> " + c.taux().toPlainString() + " %",
                Map.of("taux", avant.toPlainString()), Map.of("taux", c.taux().toPlainString()));
        return vuePlateforme();
    }

    /** Reversement fait par Nova (transfert ou virement) : la demande passe payee. */
    public VuePlateforme payer(Long id, Traitement t) {
        if (t == null || t.reference() == null || t.reference().isBlank()) {
            throw new BusinessException("Indiquez la reference du transfert ou du virement");
        }
        Reversement r = ouverte(id);
        jdbc.update("update mkt_reversement set statut = 'PAYE', traite_le = now(), traite_par = ?, reference = ? where id = ?",
                EcritureJournal.contexte().auteurNom(), t.reference().trim(), id);
        journal.plateforme("REVERSEMENT", "Reversement", "Reversement Marketplace", id, "Reversement de "
                + r.montant().toPlainString() + " F a " + r.entreprise() + " (" + t.reference().trim() + ")", null, null);
        return vuePlateforme();
    }

    public VuePlateforme refuser(Long id, Traitement t) {
        if (t == null || t.motif() == null || t.motif().isBlank()) {
            throw new BusinessException("Indiquez le motif du refus");
        }
        Reversement r = ouverte(id);
        jdbc.update("update mkt_reversement set statut = 'REFUSE', traite_le = now(), traite_par = ?, motif = ? where id = ?",
                EcritureJournal.contexte().auteurNom(), t.motif().trim(), id);
        journal.plateforme("REFUS_REVERSEMENT", "Reversement", "Reversement Marketplace", id, "Demande de "
                + r.montant().toPlainString() + " F de " + r.entreprise() + " refusee : " + t.motif().trim(), null, null);
        return vuePlateforme();
    }

    /** Commande payee en ligne puis annulee : Nova a rembourse le client. */
    public VuePlateforme rembourser(Long commandeId, Traitement t) {
        if (t == null || t.reference() == null || t.reference().isBlank()) {
            throw new BusinessException("Indiquez la reference du remboursement");
        }
        int n = jdbc.update("""
                update mkt_commande set statut_paiement = 'REMBOURSEE', rembourse_le = now(), rembourse_par = ?,
                       reference_remboursement = ?
                where id = ? and statut = 'ANNULEE' and statut_paiement = 'PAYEE' and payee_en_ligne
                """, EcritureJournal.contexte().auteurNom(), t.reference().trim(), commandeId);
        if (n == 0) {
            throw new BusinessException("Cette commande n'est plus a rembourser");
        }
        journal.plateforme("REMBOURSEMENT", "CommandeEnLigne", "Commande en ligne", commandeId,
                "Commande en ligne remboursee au client (" + t.reference().trim() + ")", null, null);
        return vuePlateforme();
    }

    /** Paiement de trop : Nova l'a rendu au client. */
    public VuePlateforme rembourserPaiement(String reference, Traitement t) {
        if (t == null || t.reference() == null || t.reference().isBlank()) {
            throw new BusinessException("Indiquez la reference du remboursement");
        }
        int n = jdbc.update("""
                update mkt_paiement_paygate set rembourse_le = now(), rembourse_par = ?, reference_remboursement = ?
                where reference = ? and a_rembourser and rembourse_le is null
                """, EcritureJournal.contexte().auteurNom(), t.reference().trim(), reference);
        if (n == 0) {
            // Acompte d'hotel arrive apres l'annulation.
            n = jdbc.update("""
                    update htl_reservation set rembourse_le = now(), rembourse_par = ?, reference_remboursement = ?
                    where paygate_identifiant = ? and a_rembourser and rembourse_le is null
                    """, EcritureJournal.contexte().auteurNom(), t.reference().trim(), reference);
        }
        if (n == 0) {
            throw new BusinessException("Ce paiement n'est plus a rembourser");
        }
        journal.plateforme("REMBOURSEMENT", "PaiementPayGate", "Paiement en ligne", null,
                "Paiement PayGate " + reference + " rembourse au client (" + t.reference().trim() + ")", null, null);
        return vuePlateforme();
    }

    // ------------------------------------------------------------------ calculs

    Solde solde(Long entrepriseId) {
        return jdbc.queryForObject("""
                select
                  coalesce(sum(case when c.statut = 'LIVREE' then c.total - coalesce(c.commission_montant, 0) end), 0),
                  coalesce(sum(case when c.statut not in ('LIVREE', 'ANNULEE') then c.total - coalesce(c.commission_montant, 0) end), 0),
                  coalesce(sum(case when c.statut = 'LIVREE' then coalesce(c.commission_montant, 0) end), 0),
                  count(*) filter (where c.statut = 'ANNULEE' and c.statut_paiement = 'PAYEE'),
                  (select coalesce(sum(montant), 0) from mkt_reversement where entreprise_id = ? and statut = 'PAYE'),
                  (select coalesce(sum(montant), 0) from mkt_reversement where entreprise_id = ? and statut = 'DEMANDE'),
                  (select coalesce(sum(montant), 0) from ecl_paiement_en_ligne where entreprise_id = ? and statut = 'PAYE'),
                  (select coalesce(sum(acompte_demande), 0) from htl_reservation where entreprise_id = ? and acompte_paye_le is not null)
                from mkt_commande c
                where c.entreprise_id = ? and c.payee_en_ligne
                """, (rs, i) -> {
            // Scolarite payee en ligne par les parents (module Ecole) : due a l'ecole des sa reception, sans commission.
            BigDecimal scolarite = rs.getBigDecimal(7);
            // Acomptes des reservations d'hotel : dus a l'hotel des leur reception, sans commission.
            BigDecimal hotel = rs.getBigDecimal(8);
            BigDecimal acquis = rs.getBigDecimal(1).add(scolarite).add(hotel);
            BigDecimal reverse = rs.getBigDecimal(5);
            BigDecimal demande = rs.getBigDecimal(6);
            return new Solde(acquis.subtract(reverse).subtract(demande), rs.getBigDecimal(2), demande, reverse,
                    rs.getBigDecimal(3), rs.getLong(4), scolarite, hotel);
        }, entrepriseId, entrepriseId, entrepriseId, entrepriseId, entrepriseId);
    }

    private BigDecimal taux() {
        return jdbc.query("select marketplace_commission_taux from plateforme_parametres where id = 1",
                rs -> rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO);
    }

    private Reversement ouverte(Long id) {
        List<Reversement> r = reversements("where r.id = ? and r.statut = 'DEMANDE' for update of r", id);
        if (r.isEmpty()) {
            throw new ResourceNotFoundException("Demande de reversement introuvable ou deja traitee");
        }
        return r.get(0);
    }

    private Map<Long, String> noms() {
        Map<Long, String> noms = new java.util.HashMap<>();
        jdbc.query("select id, nom from entreprise", rs -> {
            noms.put(rs.getLong(1), rs.getString(2));
        });
        return noms;
    }

    private List<Reversement> reversements(String suite, Object... params) {
        return jdbc.query("""
                select r.id, r.entreprise_id, e.nom, r.montant, r.moyen, r.coordonnees, r.statut, r.demande_le,
                       r.demande_par, r.traite_le, r.traite_par, r.reference, r.motif
                from mkt_reversement r join entreprise e on e.id = r.entreprise_id
                """ + suite, (rs, i) -> new Reversement(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBigDecimal(4),
                rs.getString(5), rs.getString(6), rs.getString(7), instant(rs, 8), rs.getString(9), instant(rs, 10),
                rs.getString(11), rs.getString(12), rs.getString(13)), params == null ? new Object[0] : params);
    }

    private List<CommandePayee> commandes(String suite, Object... params) {
        return jdbc.query("""
                select c.id, c.entreprise_id, e.nom, c.numero, c.date_commande, c.client_nom, c.total,
                       coalesce(c.commission_montant, 0), c.statut, c.statut_paiement, c.reseau_paiement,
                       c.reference_paiement, c.rembourse_le, c.reference_remboursement
                from mkt_commande c join entreprise e on e.id = c.entreprise_id
                where c.payee_en_ligne
                """ + suite, (rs, i) -> new CommandePayee(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                instant(rs, 5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                rs.getBigDecimal(7).subtract(rs.getBigDecimal(8)), rs.getString(9), rs.getString(10), rs.getString(11),
                rs.getString(12), instant(rs, 13), rs.getString(14)), params == null ? new Object[0] : params);
    }

    private static Instant instant(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        java.sql.Timestamp t = rs.getTimestamp(i);
        return t == null ? null : t.toInstant();
    }
}
