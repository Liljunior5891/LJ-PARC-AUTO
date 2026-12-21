-- =============================================================================
-- V126 : module « Paie et RH ».
--
-- Fiche de paie de chaque employe (salaire de base, primes fixes, personnes a
-- charge, mode de paiement), avances sur salaire, bulletins mensuels et
-- reglages : cotisations (CNSS du Togo preremplie) et bareme annuel de l'IRPP,
-- modifiables par l'administrateur. Les absences et retards releves par la
-- Presence sont proposes en retenue sur le bulletin, que le RH garde ou retire.
-- Profil RESPONSABLE_RH : personnel et paie ; l'employe relie a un compte lit
-- ses bulletins valides.
-- =============================================================================

ALTER TABLE utilisateur_role DROP CONSTRAINT IF EXISTS ck_utilisateur_role_valeur;
ALTER TABLE utilisateur_role ADD CONSTRAINT ck_utilisateur_role_valeur
    CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR', 'GERANT', 'CAISSIER',
                    'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE',
                    'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE',
                    'PROF', 'SURVEILLANT', 'CORRECTEUR', 'RESPONSABLE_RH'));

-- Prix du module dans chaque formule : celui de la presence, a ajuster par le super-administrateur.
INSERT INTO abo_formule_prix (formule_id, module, prix_mensuel)
SELECT p.formule_id, 'PAIE', p.prix_mensuel
FROM abo_formule_prix p
WHERE p.module = 'PRESENCE'
ON CONFLICT (formule_id, module) DO NOTHING;

-- ------------------------------------------------------------------ reglages
CREATE TABLE paie_reglage (
    id                        BIGSERIAL PRIMARY KEY,
    entreprise_id             BIGINT NOT NULL REFERENCES entreprise (id),
    -- Jours et heures de travail d'un mois : prix d'une journee et d'une minute pour les retenues.
    jours_par_mois            INTEGER NOT NULL DEFAULT 26,
    heures_par_jour           NUMERIC(4, 2) NOT NULL DEFAULT 8,
    -- Abattement pour frais professionnels sur le revenu imposable, en %, plafonne par mois (nul = sans plafond).
    abattement_taux           NUMERIC(5, 2) NOT NULL DEFAULT 28,
    abattement_plafond        NUMERIC(14, 2),
    -- Deduction mensuelle par personne a charge, dans la limite du nombre maximum.
    deduction_par_charge      NUMERIC(14, 2) NOT NULL DEFAULT 10000,
    charges_max               INTEGER NOT NULL DEFAULT 6,
    -- Proposer en retenue les absences et retards de la Presence.
    retenue_presence          BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le                   TIMESTAMPTZ,
    cree_par                  VARCHAR(100),
    modifie_le                TIMESTAMPTZ,
    modifie_par               VARCHAR(100),
    version                   INTEGER,
    CONSTRAINT uk_paie_reglage UNIQUE (entreprise_id),
    CONSTRAINT ck_paie_reglage_valeurs CHECK (jours_par_mois BETWEEN 1 AND 31 AND heures_par_jour > 0
        AND abattement_taux BETWEEN 0 AND 100 AND deduction_par_charge >= 0 AND charges_max >= 0)
);

-- Cotisations sociales : part salariale et part patronale, plafond mensuel de la base (nul = sans plafond).
CREATE TABLE paie_cotisation (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    libelle         VARCHAR(80) NOT NULL,
    taux_salarie    NUMERIC(5, 2) NOT NULL DEFAULT 0,
    taux_employeur  NUMERIC(5, 2) NOT NULL DEFAULT 0,
    plafond         NUMERIC(14, 2),
    ordre           INTEGER NOT NULL DEFAULT 0,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_paie_cotisation_taux CHECK (taux_salarie BETWEEN 0 AND 100 AND taux_employeur BETWEEN 0 AND 100)
);

-- Bareme annuel de l'IRPP : chaque tranche part de son seuil, jusqu'au seuil suivant.
CREATE TABLE paie_tranche_irpp (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    seuil           NUMERIC(14, 2) NOT NULL,
    taux            NUMERIC(5, 2) NOT NULL,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_paie_tranche CHECK (seuil >= 0 AND taux BETWEEN 0 AND 100)
);

-- ------------------------------------------------------------------ personnel
CREATE TABLE paie_employe (
    id                    BIGSERIAL PRIMARY KEY,
    entreprise_id         BIGINT NOT NULL REFERENCES entreprise (id),
    matricule             VARCHAR(20) NOT NULL,
    nom                   VARCHAR(80) NOT NULL,
    prenom                VARCHAR(80),
    telephone             VARCHAR(30),
    email                 VARCHAR(150),
    fonction              VARCHAR(80),
    service               VARCHAR(80),
    type_contrat          VARCHAR(20) NOT NULL DEFAULT 'CDI',
    date_embauche         DATE,
    date_sortie           DATE,
    numero_cnss           VARCHAR(30),
    salaire_base          NUMERIC(14, 2) NOT NULL DEFAULT 0,
    personnes_a_charge    INTEGER NOT NULL DEFAULT 0,
    soumis_cotisations    BOOLEAN NOT NULL DEFAULT TRUE,
    soumis_irpp           BOOLEAN NOT NULL DEFAULT TRUE,
    mode_paiement         VARCHAR(20) NOT NULL DEFAULT 'ESPECES',
    -- Numero de compte bancaire ou de mobile money.
    coordonnees_paiement  VARCHAR(60),
    -- Fiche de presence reliee : ses absences et retards sont proposes en retenue.
    employe_presence_id   BIGINT REFERENCES pres_employe (id),
    -- Compte utilisateur : l'employe y lit ses bulletins.
    utilisateur_id        BIGINT,
    actif                 BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le               TIMESTAMPTZ,
    cree_par              VARCHAR(100),
    modifie_le            TIMESTAMPTZ,
    modifie_par           VARCHAR(100),
    version               INTEGER,
    CONSTRAINT uk_paie_employe_matricule UNIQUE (entreprise_id, matricule),
    CONSTRAINT ck_paie_employe_contrat CHECK (type_contrat IN ('CDI', 'CDD', 'STAGE', 'JOURNALIER', 'PRESTATAIRE')),
    CONSTRAINT ck_paie_employe_mode CHECK (mode_paiement IN ('ESPECES', 'VIREMENT', 'MOBILE_MONEY', 'CHEQUE')),
    CONSTRAINT ck_paie_employe_valeurs CHECK (salaire_base >= 0 AND personnes_a_charge >= 0)
);
CREATE UNIQUE INDEX uk_paie_employe_presence ON paie_employe (entreprise_id, employe_presence_id) WHERE employe_presence_id IS NOT NULL;
CREATE UNIQUE INDEX uk_paie_employe_utilisateur ON paie_employe (entreprise_id, utilisateur_id) WHERE utilisateur_id IS NOT NULL;

-- Primes et indemnites versees chaque mois (transport, logement...).
CREATE TABLE paie_element_fixe (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    employe_id      BIGINT NOT NULL REFERENCES paie_employe (id) ON DELETE CASCADE,
    libelle         VARCHAR(80) NOT NULL,
    montant         NUMERIC(14, 2) NOT NULL,
    imposable       BOOLEAN NOT NULL DEFAULT TRUE,
    cotisable       BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_paie_element_montant CHECK (montant > 0)
);

-- Avance sur salaire, retenue sur le bulletin du mois choisi.
CREATE TABLE paie_avance (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    employe_id      BIGINT NOT NULL REFERENCES paie_employe (id),
    date_avance     DATE NOT NULL,
    montant         NUMERIC(14, 2) NOT NULL,
    mois_retenue    VARCHAR(7) NOT NULL,
    motif           VARCHAR(255),
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_paie_avance_montant CHECK (montant > 0)
);

-- ------------------------------------------------------------------ bulletins
CREATE TABLE paie_bulletin (
    id                      BIGSERIAL PRIMARY KEY,
    entreprise_id           BIGINT NOT NULL REFERENCES entreprise (id),
    employe_id              BIGINT NOT NULL REFERENCES paie_employe (id),
    mois                    VARCHAR(7) NOT NULL,
    -- Copie de la fiche au moment du bulletin : il ne change plus si la fiche change.
    nom                     VARCHAR(170) NOT NULL,
    matricule               VARCHAR(20) NOT NULL,
    fonction                VARCHAR(80),
    numero_cnss             VARCHAR(30),
    salaire_base            NUMERIC(14, 2) NOT NULL,
    personnes_a_charge      INTEGER NOT NULL DEFAULT 0,
    jours_absence           INTEGER NOT NULL DEFAULT 0,
    minutes_retard          INTEGER NOT NULL DEFAULT 0,
    brut                    NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cotisations_salariales  NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cotisations_patronales  NUMERIC(14, 2) NOT NULL DEFAULT 0,
    base_imposable          NUMERIC(14, 2) NOT NULL DEFAULT 0,
    irpp                    NUMERIC(14, 2) NOT NULL DEFAULT 0,
    retenues                NUMERIC(14, 2) NOT NULL DEFAULT 0,
    net_a_payer             NUMERIC(14, 2) NOT NULL DEFAULT 0,
    statut                  VARCHAR(12) NOT NULL DEFAULT 'BROUILLON',
    valide_le               TIMESTAMPTZ,
    valide_par              VARCHAR(100),
    paye_le                 DATE,
    mode_paiement           VARCHAR(20),
    reference_paiement      VARCHAR(60),
    cree_le                 TIMESTAMPTZ,
    cree_par                VARCHAR(100),
    modifie_le              TIMESTAMPTZ,
    modifie_par             VARCHAR(100),
    version                 INTEGER,
    CONSTRAINT uk_paie_bulletin UNIQUE (entreprise_id, employe_id, mois),
    CONSTRAINT ck_paie_bulletin_statut CHECK (statut IN ('BROUILLON', 'VALIDE', 'PAYE')),
    CONSTRAINT ck_paie_bulletin_mode CHECK (mode_paiement IS NULL OR mode_paiement IN ('ESPECES', 'VIREMENT', 'MOBILE_MONEY', 'CHEQUE'))
);
CREATE INDEX ix_paie_bulletin_mois ON paie_bulletin (entreprise_id, mois);

CREATE TABLE paie_ligne_bulletin (
    id                  BIGSERIAL PRIMARY KEY,
    entreprise_id       BIGINT NOT NULL REFERENCES entreprise (id),
    bulletin_id         BIGINT NOT NULL REFERENCES paie_bulletin (id) ON DELETE CASCADE,
    ordre               INTEGER NOT NULL DEFAULT 0,
    -- GAIN, DEDUCTION (absences : diminue le brut), COTISATION, IMPOT, RETENUE (sur le net : avance...).
    nature              VARCHAR(12) NOT NULL,
    -- BASE, FIXE, SAISIE, PRESENCE, AVANCE, CALCUL.
    origine             VARCHAR(10) NOT NULL,
    libelle             VARCHAR(120) NOT NULL,
    base                NUMERIC(14, 2),
    taux                NUMERIC(6, 3),
    montant             NUMERIC(14, 2) NOT NULL,
    montant_employeur   NUMERIC(14, 2),
    imposable           BOOLEAN NOT NULL DEFAULT TRUE,
    cotisable           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le             TIMESTAMPTZ,
    cree_par            VARCHAR(100),
    modifie_le          TIMESTAMPTZ,
    modifie_par         VARCHAR(100),
    version             INTEGER,
    CONSTRAINT ck_paie_ligne_nature CHECK (nature IN ('GAIN', 'DEDUCTION', 'COTISATION', 'IMPOT', 'RETENUE')),
    CONSTRAINT ck_paie_ligne_origine CHECK (origine IN ('BASE', 'FIXE', 'SAISIE', 'PRESENCE', 'AVANCE', 'CALCUL')),
    CONSTRAINT ck_paie_ligne_montant CHECK (montant >= 0)
);
CREATE INDEX ix_paie_ligne_bulletin ON paie_ligne_bulletin (bulletin_id);
