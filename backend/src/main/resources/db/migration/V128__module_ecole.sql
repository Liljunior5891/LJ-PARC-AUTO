-- =============================================================================
-- V128 : module « Ecole et universite ».
--
-- S'appuie sur la structure de Nova Examen (etablissements, annees et periodes,
-- filieres, classes, matieres et coefficients, profs, eleves), partagee entre
-- les deux modules. Ajoute : scolarite (frais, inscriptions par annee,
-- encaissements), notes (evaluations, notes, appreciations, UE et credits pour
-- l'universite), vie scolaire (absences, retards, sanctions), emploi du temps
-- (salles, cours) et l'espace parent (comptes et sessions par telephone).
-- Profil SECRETARIAT_ECOLE.
-- =============================================================================

ALTER TABLE utilisateur_role DROP CONSTRAINT IF EXISTS ck_utilisateur_role_valeur;
ALTER TABLE utilisateur_role ADD CONSTRAINT ck_utilisateur_role_valeur
    CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR', 'GERANT', 'CAISSIER',
                    'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE',
                    'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE',
                    'PROF', 'SURVEILLANT', 'CORRECTEUR', 'RESPONSABLE_RH', 'COMPTABLE', 'SECRETARIAT_ECOLE'));

INSERT INTO abo_formule_prix (formule_id, module, prix_mensuel)
SELECT p.formule_id, 'ECOLE', p.prix_mensuel
FROM abo_formule_prix p
WHERE p.module = 'EXAMEN'
ON CONFLICT (formule_id, module) DO NOTHING;

-- Colonnes d'audit communes, repetees dans chaque table.
CREATE TABLE ecl_reglage (
    id                    BIGSERIAL PRIMARY KEY,
    entreprise_id         BIGINT NOT NULL REFERENCES entreprise (id),
    -- Moyenne d'une matiere : (moyenne de classe x poids_classe + composition x poids_composition) / somme des poids.
    poids_classe          NUMERIC(5, 2) NOT NULL DEFAULT 1,
    poids_composition     NUMERIC(5, 2) NOT NULL DEFAULT 1,
    seuil_passage         NUMERIC(5, 2) NOT NULL DEFAULT 10,
    notifier_absences     BOOLEAN NOT NULL DEFAULT TRUE,
    notifier_bulletins    BOOLEAN NOT NULL DEFAULT TRUE,
    notifier_paiements    BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_reglage UNIQUE (entreprise_id),
    CONSTRAINT ck_ecl_reglage_poids CHECK (poids_classe >= 0 AND poids_composition >= 0 AND poids_classe + poids_composition > 0)
);

-- ------------------------------------------------------------------ scolarite

CREATE TABLE ecl_frais (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    annee_id        BIGINT NOT NULL REFERENCES exa_annee (id),
    -- Nulle : toutes les classes de l'annee.
    classe_id       BIGINT REFERENCES exa_classe (id),
    libelle         VARCHAR(120) NOT NULL,
    montant         NUMERIC(14, 2) NOT NULL,
    echeance        DATE,
    -- Frais d'inscription : dus par les nouveaux eleves seulement.
    nouveaux_seulement BOOLEAN NOT NULL DEFAULT FALSE,
    ordre           INTEGER NOT NULL DEFAULT 0,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_frais_montant CHECK (montant > 0)
);
CREATE INDEX ix_ecl_frais_annee ON ecl_frais (entreprise_id, annee_id);

CREATE TABLE ecl_inscription (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(30) NOT NULL,
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    annee_id        BIGINT NOT NULL REFERENCES exa_annee (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    date_inscription DATE NOT NULL,
    nouveau         BOOLEAN NOT NULL DEFAULT TRUE,
    redoublant      BOOLEAN NOT NULL DEFAULT FALSE,
    remise          NUMERIC(14, 2) NOT NULL DEFAULT 0,
    motif_remise    VARCHAR(200),
    -- ACTIVE, ANNULEE (erreur de saisie), PARTI (abandon ou transfert en cours d'annee).
    statut          VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    -- Decision de fin d'annee : ADMIS, REDOUBLE, EXCLU ; nulle tant que l'annee n'est pas close.
    decision        VARCHAR(10),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_inscription_statut CHECK (statut IN ('ACTIVE', 'ANNULEE', 'PARTI')),
    CONSTRAINT ck_ecl_inscription_remise CHECK (remise >= 0)
);
CREATE UNIQUE INDEX uk_ecl_inscription_annee ON ecl_inscription (entreprise_id, eleve_id, annee_id) WHERE statut <> 'ANNULEE';
CREATE INDEX ix_ecl_inscription_classe ON ecl_inscription (entreprise_id, classe_id);

CREATE TABLE ecl_paiement (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(30) NOT NULL,
    inscription_id  BIGINT NOT NULL REFERENCES ecl_inscription (id),
    montant         NUMERIC(14, 2) NOT NULL,
    date_paiement   DATE NOT NULL,
    mode            VARCHAR(15) NOT NULL,
    reference       VARCHAR(80),
    payeur          VARCHAR(150),
    auteur          VARCHAR(150),
    statut          VARCHAR(10) NOT NULL DEFAULT 'VALIDE',
    annule_le       TIMESTAMPTZ,
    annule_par      VARCHAR(150),
    motif_annulation VARCHAR(255),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_paiement_montant CHECK (montant > 0),
    CONSTRAINT ck_ecl_paiement_mode CHECK (mode IN ('ESPECES', 'MOBILE_MONEY', 'VIREMENT', 'CHEQUE')),
    CONSTRAINT ck_ecl_paiement_statut CHECK (statut IN ('VALIDE', 'ANNULE'))
);
CREATE INDEX ix_ecl_paiement_inscription ON ecl_paiement (inscription_id);
CREATE INDEX ix_ecl_paiement_date ON ecl_paiement (entreprise_id, date_paiement);

-- ------------------------------------------------------------------ notes

-- Universite : unite d'enseignement d'une classe (niveau) pour un semestre (ordre de la periode).
CREATE TABLE ecl_ue (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    periode_ordre   INTEGER NOT NULL,
    code            VARCHAR(20) NOT NULL,
    nom             VARCHAR(150) NOT NULL,
    credits         NUMERIC(5, 2) NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_ue_credits CHECK (credits > 0)
);
CREATE TABLE ecl_ue_matiere (
    ue_id           BIGINT NOT NULL REFERENCES ecl_ue (id) ON DELETE CASCADE,
    matiere_id      BIGINT NOT NULL REFERENCES exa_matiere (id),
    PRIMARY KEY (ue_id, matiere_id)
);

CREATE TABLE ecl_evaluation (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    matiere_id      BIGINT NOT NULL REFERENCES exa_matiere (id),
    periode_id      BIGINT NOT NULL REFERENCES exa_periode (id),
    -- CLASSE (interrogation, devoir) ou COMPOSITION (examen de fin de periode).
    type            VARCHAR(12) NOT NULL,
    libelle         VARCHAR(120) NOT NULL,
    date_evaluation DATE NOT NULL,
    bareme          NUMERIC(5, 2) NOT NULL DEFAULT 20,
    poids           NUMERIC(5, 2) NOT NULL DEFAULT 1,
    auteur_id       BIGINT,
    auteur          VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_evaluation_type CHECK (type IN ('CLASSE', 'COMPOSITION')),
    CONSTRAINT ck_ecl_evaluation_bareme CHECK (bareme > 0 AND poids > 0)
);
CREATE INDEX ix_ecl_evaluation_classe ON ecl_evaluation (entreprise_id, classe_id, periode_id);

CREATE TABLE ecl_note (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    evaluation_id   BIGINT NOT NULL REFERENCES ecl_evaluation (id) ON DELETE CASCADE,
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    note            NUMERIC(5, 2),
    absent          BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_note UNIQUE (evaluation_id, eleve_id),
    CONSTRAINT ck_ecl_note_valeur CHECK (note IS NULL OR note >= 0)
);

-- Appreciation d'un prof (matiere) ou du conseil de classe (matiere nulle) sur une periode.
CREATE TABLE ecl_appreciation (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    periode_id      BIGINT NOT NULL REFERENCES exa_periode (id),
    matiere_id      BIGINT REFERENCES exa_matiere (id),
    texte           VARCHAR(300) NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER
);
CREATE UNIQUE INDEX uk_ecl_appreciation ON ecl_appreciation (eleve_id, periode_id, COALESCE(matiere_id, 0));

-- Periodes dont les bulletins sont publies (visibles des parents, envoyes par WhatsApp).
CREATE TABLE ecl_publication (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    periode_id      BIGINT NOT NULL REFERENCES exa_periode (id),
    publie_par      VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_publication UNIQUE (classe_id, periode_id)
);

-- ------------------------------------------------------------------ vie scolaire

CREATE TABLE ecl_absence (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    date_absence    DATE NOT NULL,
    heure_debut     TIME,
    heure_fin       TIME,
    matiere_id      BIGINT REFERENCES exa_matiere (id),
    -- ABSENCE ou RETARD.
    type            VARCHAR(8) NOT NULL,
    -- Duree en minutes (retard, ou heures de cours manquees).
    minutes         INTEGER NOT NULL DEFAULT 0,
    justifiee       BOOLEAN NOT NULL DEFAULT FALSE,
    motif           VARCHAR(255),
    saisi_par       VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_absence_type CHECK (type IN ('ABSENCE', 'RETARD')),
    CONSTRAINT ck_ecl_absence_minutes CHECK (minutes >= 0)
);
CREATE INDEX ix_ecl_absence_eleve ON ecl_absence (entreprise_id, eleve_id, date_absence);
CREATE INDEX ix_ecl_absence_classe ON ecl_absence (entreprise_id, classe_id, date_absence);

CREATE TABLE ecl_sanction (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    date_sanction   DATE NOT NULL,
    -- AVERTISSEMENT, BLAME, RETENUE, EXCLUSION_TEMPORAIRE, EXCLUSION_DEFINITIVE.
    type            VARCHAR(25) NOT NULL,
    motif           VARCHAR(300) NOT NULL,
    jours           INTEGER NOT NULL DEFAULT 0,
    auteur          VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_sanction_jours CHECK (jours >= 0)
);
CREATE INDEX ix_ecl_sanction_eleve ON ecl_sanction (entreprise_id, eleve_id);

-- ------------------------------------------------------------------ emploi du temps

CREATE TABLE ecl_salle (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    nom             VARCHAR(80) NOT NULL,
    capacite        INTEGER,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER
);

CREATE TABLE ecl_cours (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    matiere_id      BIGINT NOT NULL REFERENCES exa_matiere (id),
    prof_id         BIGINT REFERENCES exa_prof (id),
    salle_id        BIGINT REFERENCES ecl_salle (id),
    -- 1 = lundi ... 7 = dimanche.
    jour            INTEGER NOT NULL,
    heure_debut     TIME NOT NULL,
    heure_fin       TIME NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_cours_jour CHECK (jour BETWEEN 1 AND 7),
    CONSTRAINT ck_ecl_cours_heures CHECK (heure_fin > heure_debut)
);
CREATE INDEX ix_ecl_cours_classe ON ecl_cours (entreprise_id, classe_id);

-- ------------------------------------------------------------------ parents

-- Compte parent : son telephone est celui saisi sur la fiche de ses enfants (exa_eleve.telephone_parent).
CREATE TABLE ecl_parent (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    telephone       VARCHAR(20) NOT NULL,
    nom             VARCHAR(150),
    mot_de_passe_hash VARCHAR(100) NOT NULL,
    mot_de_passe_a_changer BOOLEAN NOT NULL DEFAULT TRUE,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_parent UNIQUE (entreprise_id, telephone)
);

CREATE TABLE ecl_session_parent (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    parent_id       BIGINT NOT NULL REFERENCES ecl_parent (id) ON DELETE CASCADE,
    jeton_empreinte VARCHAR(64) NOT NULL,
    expire_le       TIMESTAMPTZ NOT NULL,
    derniere_activite TIMESTAMPTZ,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_session_parent UNIQUE (jeton_empreinte)
);
