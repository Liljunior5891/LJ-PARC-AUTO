-- Fonds de roulement et apports de capitaux des agences.
--
-- Fond alloue : montant dont chaque produit (float d'un service, compte de
-- recharge, especes, banque...) a besoin pour tourner. Facultatif : un compte
-- sans fond alloue n'entre pas dans le besoin global.
ALTER TABLE agc_compte ADD COLUMN fond_alloue BIGINT;
ALTER TABLE agc_compte ADD CONSTRAINT ck_agc_compte_fond_alloue CHECK (fond_alloue IS NULL OR fond_alloue >= 0);

-- Personnes qui apportent des fonds (sans compte utilisateur), communes a
-- toutes les agences de l'entreprise.
CREATE TABLE agc_apporteur (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT       NOT NULL REFERENCES entreprise (id),
    nom           VARCHAR(150) NOT NULL,
    telephone     VARCHAR(30),
    observations  VARCHAR(500),
    actif         BOOLEAN      NOT NULL DEFAULT TRUE,
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER
);
CREATE UNIQUE INDEX uk_agc_apporteur_nom ON agc_apporteur (entreprise_id, lower(nom));

-- Apport fait a une agence : par un apporteur (l'argent entre au compte
-- choisi) ou par le benefice reinvesti (l'argent passe d'un compte de
-- l'agence, les commissions en general, au compte choisi).
CREATE TABLE agc_apport (
    id                     BIGSERIAL PRIMARY KEY,
    entreprise_id          BIGINT       NOT NULL REFERENCES entreprise (id),
    agence_id              BIGINT       NOT NULL REFERENCES agc_agence (id),
    numero                 VARCHAR(40)  NOT NULL,
    source                 VARCHAR(20)  NOT NULL,
    apporteur_id           BIGINT REFERENCES agc_apporteur (id),
    montant                BIGINT       NOT NULL,
    date_apport            DATE         NOT NULL,
    journee                DATE         NOT NULL,
    compte_id              BIGINT       NOT NULL REFERENCES agc_compte (id),
    compte_source_id       BIGINT REFERENCES agc_compte (id),
    observations           VARCHAR(500),
    statut                 VARCHAR(20)  NOT NULL DEFAULT 'VALIDE',
    auteur_nom             VARCHAR(150),
    ecriture_id            BIGINT REFERENCES agc_ecriture (id),
    annulation_ecriture_id BIGINT REFERENCES agc_ecriture (id),
    annule_le              TIMESTAMPTZ,
    annule_par_nom         VARCHAR(150),
    motif_annulation       VARCHAR(500),
    cree_le                TIMESTAMPTZ,
    cree_par               VARCHAR(100),
    modifie_le             TIMESTAMPTZ,
    modifie_par            VARCHAR(100),
    version                INTEGER,
    CONSTRAINT uk_agc_apport_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_agc_apport_montant CHECK (montant > 0),
    CONSTRAINT ck_agc_apport_statut CHECK (statut IN ('VALIDE', 'ANNULE')),
    CONSTRAINT ck_agc_apport_source CHECK (
        (source = 'APPORTEUR' AND apporteur_id IS NOT NULL AND compte_source_id IS NULL)
        OR (source = 'BENEFICE' AND apporteur_id IS NULL AND compte_source_id IS NOT NULL AND compte_source_id <> compte_id))
);
CREATE INDEX ix_agc_apport_agence ON agc_apport (agence_id, date_apport);
CREATE INDEX ix_agc_apport_apporteur ON agc_apport (apporteur_id);

-- Les apports s'ecrivent au registre sous leur propre nature.
ALTER TABLE agc_ecriture DROP CONSTRAINT ck_agc_ecriture_nature;
ALTER TABLE agc_ecriture ADD CONSTRAINT ck_agc_ecriture_nature CHECK (nature IN ('OUVERTURE', 'TRANSACTION', 'MOUVEMENT',
    'REGULARISATION', 'ANNULATION', 'DEPENSE', 'CREDIT', 'CARTE', 'COMMISSION', 'APPORT'));
