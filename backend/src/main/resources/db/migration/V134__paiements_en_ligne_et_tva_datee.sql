-- Acomptes d'hotel payes en ligne : l'argent est chez Nova, du a l'hotel ; recu trop tard, il est rendu au client.
ALTER TABLE htl_reservation
    ADD COLUMN acompte_paye_le         TIMESTAMPTZ,
    ADD COLUMN a_rembourser            BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN rembourse_le            TIMESTAMPTZ,
    ADD COLUMN rembourse_par           VARCHAR(150),
    ADD COLUMN reference_remboursement VARCHAR(100);

UPDATE htl_reservation r SET acompte_paye_le = p.cree_le
FROM (SELECT reservation_id, min(coalesce(cree_le, date_paiement::timestamptz)) AS cree_le
      FROM htl_paiement WHERE auteur = 'Paiement en ligne' GROUP BY reservation_id) p
WHERE p.reservation_id = r.id AND r.paygate_identifiant IS NOT NULL;

-- TVA de la comptabilite par date d'effet : une vente garde la TVA de son jour (0 : non assujettie).
CREATE TABLE cpt_taux_tva (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT NOT NULL REFERENCES entreprise (id),
    depuis        DATE NOT NULL,
    taux          NUMERIC(5, 2) NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_cpt_taux_tva UNIQUE (entreprise_id, depuis),
    CONSTRAINT ck_cpt_taux_tva CHECK (taux BETWEEN 0 AND 100)
);
