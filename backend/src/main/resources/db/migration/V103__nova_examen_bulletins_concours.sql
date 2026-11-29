-- Nova Examen, phases 3 et 4 :
--   - entrainement repassable, avec la meilleure note gardee ;
--   - certificats de reussite verifiables par code QR ;
--   - concours ouverts au public : inscription en ligne, frais payes par PayGate.
-- Les bulletins et les statistiques se calculent a partir des notes publiees : pas de table.

-- ------------------------------------------------------------------ reglages de l'examen
ALTER TABLE exa_examen
    -- Certificat delivre a la publication des notes, a partir d'une note minimale (nulle = a tous).
    ADD COLUMN certificat            BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN seuil_certificat      NUMERIC(6, 2),
    ADD COLUMN intitule_certificat   VARCHAR(150),
    -- Concours : inscription en ligne sans compte, frais en FCFA (0 = gratuit), places limitees.
    ADD COLUMN inscription_publique  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN frais_inscription     NUMERIC(12, 0) NOT NULL DEFAULT 0,
    ADD COLUMN places_max            INTEGER,
    ADD CONSTRAINT ck_exa_examen_seuil CHECK (seuil_certificat IS NULL OR seuil_certificat >= 0),
    ADD CONSTRAINT ck_exa_examen_frais CHECK (frais_inscription >= 0),
    ADD CONSTRAINT ck_exa_examen_places CHECK (places_max IS NULL OR places_max > 0);

-- ------------------------------------------------------------------ entrainement
ALTER TABLE exa_copie
    -- Numero de l'essai (l'entrainement se repasse) et meilleure note des essais precedents.
    ADD COLUMN tentative       INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN meilleure_note  NUMERIC(6, 2);

-- ------------------------------------------------------------------ certificats
CREATE TABLE exa_certificat (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    examen_id       BIGINT NOT NULL REFERENCES exa_examen (id),
    copie_id        BIGINT NOT NULL REFERENCES exa_copie (id) ON DELETE CASCADE,
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    -- Code imprime sous le QR ; unique sur toute la plateforme (page publique de verification).
    code            VARCHAR(16) NOT NULL,
    note            NUMERIC(6, 2) NOT NULL,
    delivre_le      TIMESTAMPTZ NOT NULL,
    -- Publication retiree ou note devenue insuffisante : le certificat n'est plus valable.
    revoque         BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_exa_certificat_copie UNIQUE (copie_id),
    CONSTRAINT uk_exa_certificat_code UNIQUE (code)
);
CREATE INDEX ix_exa_certificat_examen ON exa_certificat (examen_id);

-- ------------------------------------------------------------------ inscriptions aux concours
CREATE TABLE exa_inscription (
    id                   BIGSERIAL PRIMARY KEY,
    entreprise_id        BIGINT NOT NULL REFERENCES entreprise (id),
    examen_id            BIGINT NOT NULL REFERENCES exa_examen (id),
    -- Fiche eleve creee quand l'inscription est reglee (ou tout de suite si le concours est gratuit).
    eleve_id             BIGINT REFERENCES exa_eleve (id),
    nom                  VARCHAR(80) NOT NULL,
    prenom               VARCHAR(80),
    date_naissance       DATE,
    telephone            VARCHAR(30) NOT NULL,
    email                VARCHAR(150),
    -- EN_ATTENTE (paiement demande), PAYEE (ou gratuite), ECHOUEE (expire, annule, refuse).
    statut               VARCHAR(12) NOT NULL,
    montant              NUMERIC(12, 0) NOT NULL DEFAULT 0,
    reseau               VARCHAR(10),
    telephone_paiement   VARCHAR(20),
    paygate_identifiant  VARCHAR(40),
    tx_reference         VARCHAR(60),
    reference_paiement   VARCHAR(60),
    payee_le             TIMESTAMPTZ,
    -- Empreinte du jeton de la page de suivi du candidat (le jeton lui-meme n'est jamais garde).
    jeton_empreinte      VARCHAR(64) NOT NULL,
    -- Identifiants de connexion deja montres au candidat (le mot de passe n'est montre qu'une fois).
    identifiants_remis   BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le              TIMESTAMPTZ,
    cree_par             VARCHAR(100),
    modifie_le           TIMESTAMPTZ,
    modifie_par          VARCHAR(100),
    version              INTEGER,
    CONSTRAINT ck_exa_inscription_statut CHECK (statut IN ('EN_ATTENTE', 'PAYEE', 'ECHOUEE')),
    CONSTRAINT uk_exa_inscription_jeton UNIQUE (jeton_empreinte),
    CONSTRAINT uk_exa_inscription_paygate UNIQUE (paygate_identifiant)
);
CREATE INDEX ix_exa_inscription_examen ON exa_inscription (examen_id, statut);
CREATE INDEX ix_exa_inscription_eleve ON exa_inscription (eleve_id);
