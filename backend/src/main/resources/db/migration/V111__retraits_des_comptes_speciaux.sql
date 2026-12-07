-- =============================================================================
-- V111 : retraits et departs des financeurs d'un compte special.
--
-- Ce qui revient a un financeur (son avoir) = sa part du capital (capital x taux
-- de financement) + l'ecart entre ce qu'il a apporte et ce que son taux demandait.
--
-- RETRAIT : il reprend une partie de son avoir, dans la limite du solde du compte.
-- DEPART  : il sort du compte ; on lui verse tout son avoir : la part que le solde
--           couvre sort du compte, le reste (sa part du stock) est rachete au cout
--           par l'entreprise, qui reprend aussi son taux de financement.
--
-- Demande par l'administrateur ou le gerant ; seul l'administrateur valide, en
-- indiquant d'ou sort l'argent (compte de l'entreprise ou coffre d'un gerant).
-- =============================================================================

CREATE TABLE pdv_compte_special_retrait (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT         NOT NULL REFERENCES entreprise (id),
    compte_id         BIGINT         NOT NULL REFERENCES pdv_compte_special (id),
    numero            VARCHAR(40)    NOT NULL,
    type              VARCHAR(20)    NOT NULL,
    associe_id        BIGINT         NOT NULL REFERENCES utilisateur (id),
    associe_nom       VARCHAR(150)   NOT NULL,
    -- Demande : montant voulu (RETRAIT) ; nul pour un depart, calcule a la validation.
    montant_demande   NUMERIC(16, 2),
    -- Validation : verse au financeur = pris sur le compte + rachete par l'entreprise.
    montant           NUMERIC(16, 2),
    montant_compte    NUMERIC(16, 2),
    montant_rachat    NUMERIC(16, 2),
    taux_financement  NUMERIC(5, 2),
    motif             VARCHAR(500),
    statut            VARCHAR(20)    NOT NULL DEFAULT 'DEMANDE',
    demande_par_nom   VARCHAR(150)   NOT NULL,
    demande_le        TIMESTAMPTZ    NOT NULL,
    -- Versement : BANQUE (compte de l'entreprise) ou COFFRE d'un gerant.
    source            VARCHAR(20),
    coffre_id         BIGINT,
    banque            VARCHAR(100),
    reference         VARCHAR(80),
    date_versement    DATE,
    traite_par_nom    VARCHAR(150),
    traite_le         TIMESTAMPTZ,
    motif_refus       VARCHAR(500),
    annule_le         TIMESTAMPTZ,
    annule_par_nom    VARCHAR(150),
    motif_annulation  VARCHAR(500),
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_pdv_compte_special_retrait_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_pdv_compte_special_retrait_type CHECK (type IN ('RETRAIT', 'DEPART')),
    CONSTRAINT ck_pdv_compte_special_retrait_statut CHECK (statut IN ('DEMANDE', 'VALIDE', 'REFUSE', 'ANNULE')),
    CONSTRAINT ck_pdv_compte_special_retrait_demande CHECK (type = 'DEPART' OR montant_demande > 0),
    CONSTRAINT ck_pdv_compte_special_retrait_montants CHECK (
        statut <> 'VALIDE' OR (montant >= 0 AND montant_compte >= 0 AND montant_rachat >= 0
                               AND montant = montant_compte + montant_rachat AND source IS NOT NULL
                               AND date_versement IS NOT NULL)),
    CONSTRAINT ck_pdv_compte_special_retrait_source CHECK (
        source IS NULL OR (source = 'BANQUE' AND coffre_id IS NULL) OR (source = 'COFFRE' AND coffre_id IS NOT NULL))
);
CREATE INDEX idx_pdv_compte_special_retrait ON pdv_compte_special_retrait (compte_id, statut);
CREATE INDEX idx_pdv_compte_special_retrait_source ON pdv_compte_special_retrait (entreprise_id, source, statut);
-- Un seul depart en attente ou en cours par financeur et par compte.
CREATE UNIQUE INDEX uk_pdv_compte_special_depart ON pdv_compte_special_retrait (compte_id, associe_id)
    WHERE type = 'DEPART' AND statut = 'DEMANDE';
