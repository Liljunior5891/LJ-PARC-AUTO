-- =============================================================================
-- V127 : module « Comptabilite » (SYSCOHADA revise).
--
-- Plan comptable de l'entreprise (precharge, modifiable), ecritures et leurs
-- lignes, mois clotures, reglages (TVA, date de debut) et compte de charge de
-- chaque categorie de depense. Les operations des autres modules (ventes,
-- depenses, achats, reglements, paie, recettes et factures du parc) passent
-- leurs ecritures des qu'elles sont validees : chaque ecriture garde sa source,
-- et Nova n'ecrit que l'ecart entre ce que la source demande et ce qui est deja
-- comptabilise (une annulation passe l'ecriture inverse, sans doublon).
-- Profil COMPTABLE : la comptabilite seule.
-- =============================================================================

ALTER TABLE utilisateur_role DROP CONSTRAINT IF EXISTS ck_utilisateur_role_valeur;
ALTER TABLE utilisateur_role ADD CONSTRAINT ck_utilisateur_role_valeur
    CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR', 'GERANT', 'CAISSIER',
                    'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE',
                    'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE',
                    'PROF', 'SURVEILLANT', 'CORRECTEUR', 'RESPONSABLE_RH', 'COMPTABLE'));

INSERT INTO abo_formule_prix (formule_id, module, prix_mensuel)
SELECT p.formule_id, 'COMPTABILITE', p.prix_mensuel
FROM abo_formule_prix p
WHERE p.module = 'POINT_DE_VENTE'
ON CONFLICT (formule_id, module) DO NOTHING;

CREATE TABLE cpt_reglage (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    -- Les operations anterieures ne sont pas reprises, sauf demande (« Reprendre l'historique »).
    date_debut      DATE NOT NULL,
    assujetti_tva   BOOLEAN NOT NULL DEFAULT TRUE,
    taux_tva        NUMERIC(5, 2) NOT NULL DEFAULT 18,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_cpt_reglage UNIQUE (entreprise_id),
    CONSTRAINT ck_cpt_reglage_tva CHECK (taux_tva BETWEEN 0 AND 100)
);

CREATE TABLE cpt_compte (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(12) NOT NULL,
    libelle         VARCHAR(150) NOT NULL,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_cpt_compte UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_cpt_compte_numero CHECK (numero ~ '^[1-9][0-9]{1,11}$')
);

-- Compte de charge d'une categorie de depense (« PDV:12 », « PARC:CARBURANT », « CHARGE:4 »).
CREATE TABLE cpt_affectation (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    cle             VARCHAR(40) NOT NULL,
    compte          VARCHAR(12) NOT NULL,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_cpt_affectation UNIQUE (entreprise_id, cle)
);

-- Mois clotures : plus aucune ecriture n'y entre.
CREATE TABLE cpt_cloture (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    mois            VARCHAR(7) NOT NULL,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_cpt_cloture UNIQUE (entreprise_id, mois)
);

CREATE TABLE cpt_ecriture (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(30) NOT NULL,
    -- VE ventes, AC achats, CA caisse, BQ banque, PA paie, OD operations diverses.
    journal         VARCHAR(2) NOT NULL,
    date_ecriture   DATE NOT NULL,
    libelle         VARCHAR(200) NOT NULL,
    piece           VARCHAR(60),
    -- Operation d'un module : type, identifiant et etape (VALIDATION, PAIEMENT...) ; nulle pour une saisie.
    source_type     VARCHAR(30),
    source_id       BIGINT,
    source_etape    VARCHAR(20),
    auteur          VARCHAR(150),
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_cpt_ecriture_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_cpt_ecriture_journal CHECK (journal IN ('VE', 'AC', 'CA', 'BQ', 'PA', 'OD'))
);
CREATE INDEX ix_cpt_ecriture_date ON cpt_ecriture (entreprise_id, date_ecriture);
CREATE INDEX ix_cpt_ecriture_source ON cpt_ecriture (entreprise_id, source_type, source_id);

CREATE TABLE cpt_ligne (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    ecriture_id     BIGINT NOT NULL REFERENCES cpt_ecriture (id) ON DELETE CASCADE,
    compte          VARCHAR(12) NOT NULL,
    libelle         VARCHAR(200),
    debit           NUMERIC(16, 2) NOT NULL DEFAULT 0,
    credit          NUMERIC(16, 2) NOT NULL DEFAULT 0,
    -- Rapprochement bancaire : date du releve ou la ligne a ete pointee.
    rapproche_le    DATE,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_cpt_ligne_sens CHECK (debit >= 0 AND credit >= 0 AND (debit = 0 OR credit = 0))
);
CREATE INDEX ix_cpt_ligne_ecriture ON cpt_ligne (ecriture_id);
CREATE INDEX ix_cpt_ligne_compte ON cpt_ligne (entreprise_id, compte);
