-- =============================================================================
-- V101 : module « Nova Examen » (phase 1 : socle et passation surveillee).
--
-- L'entreprise represente une organisation (ecole, universite, centre de
-- formation, recruteur, organisateur de concours) qui ouvre un ou plusieurs
-- etablissements. Chaque etablissement a ses annees scolaires decoupees en
-- trimestres ou semestres, ses filieres, ses classes et ses matieres. Les profs,
-- surveillants et correcteurs sont des comptes utilisateurs ; les eleves, non :
-- ils se connectent avec le code de leur etablissement, leur matricule et leur
-- mot de passe, sur l'espace eleve (sessions a part, comme les bornes de presence).
--
-- Un examen porte ses propres questions (pas de banque) et ses reglages de
-- surveillance. La copie d'un eleve garde l'ordre tire au hasard de ses
-- questions et de ses choix, ses reponses (envoyees au fil de l'eau, ou au retour
-- du reseau) et son journal d'incidents (sorties, perte de reseau...).
-- =============================================================================

ALTER TABLE utilisateur_role DROP CONSTRAINT IF EXISTS ck_utilisateur_role_valeur;
ALTER TABLE utilisateur_role ADD CONSTRAINT ck_utilisateur_role_valeur
    CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR', 'GERANT', 'CAISSIER',
                    'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE',
                    'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE',
                    'PROF', 'SURVEILLANT', 'CORRECTEUR'));

-- Prix du module dans chaque formule : celui du point de vente, a ajuster par le super-administrateur.
INSERT INTO abo_formule_prix (formule_id, module, prix_mensuel)
SELECT p.formule_id, 'EXAMEN', p.prix_mensuel
FROM abo_formule_prix p
WHERE p.module = 'POINT_DE_VENTE'
ON CONFLICT (formule_id, module) DO NOTHING;
-- Plafond d'eleves actifs dans chaque formule (nul = illimite).
ALTER TABLE abo_formule ADD COLUMN max_eleves INTEGER;
ALTER TABLE abo_formule ADD CONSTRAINT ck_abo_formule_max_eleves CHECK (max_eleves IS NULL OR max_eleves >= 0);
UPDATE abo_formule SET max_eleves = 100 WHERE nom = 'Essentiel';
UPDATE abo_formule SET max_eleves = 500 WHERE nom = 'Pro';

-- ------------------------------------------------------------------ structure
CREATE TABLE exa_etablissement (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    nom            VARCHAR(120) NOT NULL,
    -- Code court que l'eleve tape pour se connecter ; unique sur toute la plateforme.
    code_public    VARCHAR(8) NOT NULL,
    adresse        VARCHAR(255),
    telephone      VARCHAR(30),
    actif          BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_exa_etablissement_nom UNIQUE (entreprise_id, nom),
    CONSTRAINT uk_exa_etablissement_code UNIQUE (code_public)
);

CREATE TABLE exa_annee (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id  BIGINT NOT NULL REFERENCES exa_etablissement (id),
    libelle           VARCHAR(40) NOT NULL,
    debut             DATE NOT NULL,
    fin               DATE NOT NULL,
    decoupage         VARCHAR(12) NOT NULL,
    -- Annee proposee par defaut dans les ecrans ; une seule par etablissement.
    courante          BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_exa_annee_libelle UNIQUE (etablissement_id, libelle),
    CONSTRAINT ck_exa_annee_dates CHECK (fin > debut),
    CONSTRAINT ck_exa_annee_decoupage CHECK (decoupage IN ('TRIMESTRE', 'SEMESTRE'))
);
CREATE UNIQUE INDEX uk_exa_annee_courante ON exa_annee (etablissement_id) WHERE courante;

CREATE TABLE exa_periode (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    annee_id       BIGINT NOT NULL REFERENCES exa_annee (id) ON DELETE CASCADE,
    libelle        VARCHAR(40) NOT NULL,
    ordre          INTEGER NOT NULL,
    debut          DATE NOT NULL,
    fin            DATE NOT NULL,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_exa_periode_ordre UNIQUE (annee_id, ordre),
    CONSTRAINT ck_exa_periode_dates CHECK (fin >= debut)
);

-- Departement ou filiere : regroupe des classes (facultatif).
CREATE TABLE exa_filiere (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id  BIGINT NOT NULL REFERENCES exa_etablissement (id),
    nom               VARCHAR(100) NOT NULL,
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_exa_filiere_nom UNIQUE (etablissement_id, nom)
);

CREATE TABLE exa_classe (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id  BIGINT NOT NULL REFERENCES exa_etablissement (id),
    annee_id          BIGINT NOT NULL REFERENCES exa_annee (id),
    filiere_id        BIGINT REFERENCES exa_filiere (id),
    nom               VARCHAR(80) NOT NULL,
    niveau            VARCHAR(40),
    actif             BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_exa_classe_nom UNIQUE (annee_id, nom)
);

CREATE TABLE exa_matiere (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id  BIGINT NOT NULL REFERENCES exa_etablissement (id),
    nom               VARCHAR(100) NOT NULL,
    code              VARCHAR(20),
    coefficient       NUMERIC(5, 2) NOT NULL DEFAULT 1,
    actif             BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_exa_matiere_nom UNIQUE (etablissement_id, nom),
    CONSTRAINT ck_exa_matiere_coefficient CHECK (coefficient > 0)
);

-- ------------------------------------------------------------------ personnes
-- Fiche du prof, reliee a son compte utilisateur (profil PROF).
CREATE TABLE exa_prof (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    utilisateur_id  BIGINT NOT NULL REFERENCES utilisateur (id),
    domaine         VARCHAR(120),
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_exa_prof_utilisateur UNIQUE (entreprise_id, utilisateur_id)
);

-- Le prof enseigne telle matiere dans telle classe.
CREATE TABLE exa_affectation (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    prof_id        BIGINT NOT NULL REFERENCES exa_prof (id) ON DELETE CASCADE,
    classe_id      BIGINT NOT NULL REFERENCES exa_classe (id) ON DELETE CASCADE,
    matiere_id     BIGINT NOT NULL REFERENCES exa_matiere (id) ON DELETE CASCADE,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_exa_affectation UNIQUE (prof_id, classe_id, matiere_id)
);

CREATE TABLE exa_eleve (
    id                     BIGSERIAL PRIMARY KEY,
    entreprise_id          BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id       BIGINT NOT NULL REFERENCES exa_etablissement (id),
    classe_id              BIGINT REFERENCES exa_classe (id),
    matricule              VARCHAR(30) NOT NULL,
    nom                    VARCHAR(80) NOT NULL,
    prenom                 VARCHAR(80),
    sexe                   VARCHAR(1),
    date_naissance         DATE,
    telephone              VARCHAR(30),
    email                  VARCHAR(150),
    nom_parent             VARCHAR(120),
    telephone_parent       VARCHAR(30),
    mot_de_passe_hash      VARCHAR(100) NOT NULL,
    mot_de_passe_a_changer BOOLEAN NOT NULL DEFAULT TRUE,
    -- Amenagement : temps supplementaire sur chaque examen (pourcentage regle par l'examen).
    tiers_temps            BOOLEAN NOT NULL DEFAULT FALSE,
    actif                  BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le                TIMESTAMPTZ,
    cree_par               VARCHAR(100),
    modifie_le             TIMESTAMPTZ,
    modifie_par            VARCHAR(100),
    version                INTEGER,
    CONSTRAINT uk_exa_eleve_matricule UNIQUE (etablissement_id, matricule),
    CONSTRAINT ck_exa_eleve_sexe CHECK (sexe IS NULL OR sexe IN ('F', 'M'))
);
CREATE INDEX ix_exa_eleve_classe ON exa_eleve (classe_id);

-- Session de l'espace eleve : seule l'empreinte du jeton est gardee.
CREATE TABLE exa_session_eleve (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT NOT NULL REFERENCES entreprise (id),
    eleve_id          BIGINT NOT NULL REFERENCES exa_eleve (id) ON DELETE CASCADE,
    jeton_empreinte   VARCHAR(64) NOT NULL,
    expire_le         TIMESTAMPTZ NOT NULL,
    derniere_activite TIMESTAMPTZ,
    appareil          VARCHAR(255),
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_exa_session_jeton UNIQUE (jeton_empreinte)
);

-- ------------------------------------------------------------------ examens
CREATE TABLE exa_examen (
    id                         BIGSERIAL PRIMARY KEY,
    entreprise_id              BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id           BIGINT NOT NULL REFERENCES exa_etablissement (id),
    matiere_id                 BIGINT NOT NULL REFERENCES exa_matiere (id),
    periode_id                 BIGINT REFERENCES exa_periode (id),
    -- Compte (prof ou administrateur) qui a cree l'examen.
    auteur_id                  BIGINT NOT NULL REFERENCES utilisateur (id),
    titre                      VARCHAR(150) NOT NULL,
    consignes                  TEXT,
    type                       VARCHAR(15) NOT NULL,
    statut                     VARCHAR(12) NOT NULL DEFAULT 'BROUILLON',
    -- Fenetre pendant laquelle l'eleve peut commencer ; la copie se ferme au plus tard a la fin.
    debut                      TIMESTAMPTZ NOT NULL,
    fin                        TIMESTAMPTZ NOT NULL,
    duree_minutes              INTEGER NOT NULL,
    note_sur                   NUMERIC(6, 2) NOT NULL DEFAULT 20,
    coefficient                NUMERIC(5, 2) NOT NULL DEFAULT 1,
    -- Code donne par le prof ou le surveillant le jour J ; nul = pas de code.
    code_acces                 VARCHAR(8),
    melanger_questions         BOOLEAN NOT NULL DEFAULT TRUE,
    melanger_reponses          BOOLEAN NOT NULL DEFAULT TRUE,
    retour_arriere             BOOLEAN NOT NULL DEFAULT TRUE,
    plein_ecran                BOOLEAN NOT NULL DEFAULT TRUE,
    bloquer_copier             BOOLEAN NOT NULL DEFAULT TRUE,
    filigrane                  BOOLEAN NOT NULL DEFAULT TRUE,
    -- Que faire quand l'eleve sort de l'examen au-dela des sorties tolerees.
    reaction_sortie            VARCHAR(12) NOT NULL DEFAULT 'AVERTIR',
    sorties_tolerees           INTEGER NOT NULL DEFAULT 3,
    camera                     BOOLEAN NOT NULL DEFAULT FALSE,
    camera_intervalle_secondes INTEGER NOT NULL DEFAULT 60,
    tiers_temps_pourcent       INTEGER NOT NULL DEFAULT 33,
    notes_publiees             BOOLEAN NOT NULL DEFAULT FALSE,
    notes_publiees_le          TIMESTAMPTZ,
    corrige_visible            BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le                    TIMESTAMPTZ,
    cree_par                   VARCHAR(100),
    modifie_le                 TIMESTAMPTZ,
    modifie_par                VARCHAR(100),
    version                    INTEGER,
    CONSTRAINT ck_exa_examen_type CHECK (type IN ('DEVOIR', 'EXAMEN', 'ENTRAINEMENT', 'CONCOURS')),
    CONSTRAINT ck_exa_examen_statut CHECK (statut IN ('BROUILLON', 'PUBLIE', 'CLOS')),
    CONSTRAINT ck_exa_examen_dates CHECK (fin > debut),
    CONSTRAINT ck_exa_examen_duree CHECK (duree_minutes BETWEEN 1 AND 1440),
    CONSTRAINT ck_exa_examen_note CHECK (note_sur > 0 AND coefficient > 0),
    CONSTRAINT ck_exa_examen_reaction CHECK (reaction_sortie IN ('AVERTIR', 'VERROUILLER', 'SOUMETTRE')),
    CONSTRAINT ck_exa_examen_sorties CHECK (sorties_tolerees BETWEEN 0 AND 100),
    CONSTRAINT ck_exa_examen_camera CHECK (camera_intervalle_secondes BETWEEN 15 AND 600),
    CONSTRAINT ck_exa_examen_tiers CHECK (tiers_temps_pourcent BETWEEN 0 AND 200)
);
CREATE INDEX ix_exa_examen_etablissement ON exa_examen (etablissement_id, debut);

CREATE TABLE exa_examen_classe (
    examen_id  BIGINT NOT NULL REFERENCES exa_examen (id) ON DELETE CASCADE,
    classe_id  BIGINT NOT NULL REFERENCES exa_classe (id),
    PRIMARY KEY (examen_id, classe_id)
);

CREATE TABLE exa_question (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    examen_id       BIGINT NOT NULL REFERENCES exa_examen (id) ON DELETE CASCADE,
    ordre           INTEGER NOT NULL,
    type            VARCHAR(20) NOT NULL,
    -- Enonce en texte enrichi ; les formules s'ecrivent entre $...$.
    enonce          TEXT NOT NULL,
    points          NUMERIC(6, 2) NOT NULL DEFAULT 1,
    -- Temps limite de la question (nul = pas de limite propre).
    duree_secondes  INTEGER,
    -- Reglages propres au type (choix, bonnes reponses, tolerance...), en JSON.
    donnees         TEXT NOT NULL DEFAULT '{}',
    -- Explication montree avec le corrige.
    explication     TEXT,
    media_chemin    VARCHAR(255),
    media_nom       VARCHAR(255),
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_exa_question_type CHECK (type IN ('QCM_UNIQUE', 'QCM_MULTIPLE', 'VRAI_FAUX', 'REPONSE_COURTE',
        'NUMERIQUE', 'REDACTION', 'APPARIEMENT', 'ORDRE', 'TEXTE_A_TROUS', 'FICHIER')),
    CONSTRAINT ck_exa_question_points CHECK (points >= 0),
    CONSTRAINT ck_exa_question_duree CHECK (duree_secondes IS NULL OR duree_secondes BETWEEN 5 AND 7200)
);
CREATE INDEX ix_exa_question_examen ON exa_question (examen_id, ordre);

-- ------------------------------------------------------------------ passation
CREATE TABLE exa_copie (
    id                  BIGSERIAL PRIMARY KEY,
    entreprise_id       BIGINT NOT NULL REFERENCES entreprise (id),
    examen_id           BIGINT NOT NULL REFERENCES exa_examen (id),
    eleve_id            BIGINT NOT NULL REFERENCES exa_eleve (id),
    statut              VARCHAR(12) NOT NULL DEFAULT 'EN_COURS',
    commencee_le        TIMESTAMPTZ NOT NULL,
    fin_prevue          TIMESTAMPTZ NOT NULL,
    remise_le           TIMESTAMPTZ,
    -- Remise faite par le systeme (temps ecoule, sorties) plutot que par l'eleve.
    remise_auto         BOOLEAN NOT NULL DEFAULT FALSE,
    motif_remise        VARCHAR(120),
    -- Reponses arrivees apres la fin prevue (eleve hors ligne) : a juger par le prof.
    remise_tardive      BOOLEAN NOT NULL DEFAULT FALSE,
    -- Ordre tire au hasard : liste des questions, et ordre des choix par question (JSON).
    ordre_questions     TEXT NOT NULL,
    ordre_choix         TEXT NOT NULL DEFAULT '{}',
    sorties             INTEGER NOT NULL DEFAULT 0,
    minutes_ajoutees    INTEGER NOT NULL DEFAULT 0,
    points_auto         NUMERIC(8, 2),
    -- Des questions attendent une correction a la main (redaction, fichier).
    a_corriger          BOOLEAN NOT NULL DEFAULT FALSE,
    note                NUMERIC(6, 2),
    cree_le             TIMESTAMPTZ,
    cree_par            VARCHAR(100),
    modifie_le          TIMESTAMPTZ,
    modifie_par         VARCHAR(100),
    version             INTEGER,
    CONSTRAINT uk_exa_copie UNIQUE (examen_id, eleve_id),
    CONSTRAINT ck_exa_copie_statut CHECK (statut IN ('EN_COURS', 'VERROUILLEE', 'REMISE'))
);
CREATE INDEX ix_exa_copie_en_cours ON exa_copie (fin_prevue) WHERE statut <> 'REMISE';

CREATE TABLE exa_reponse (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    copie_id        BIGINT NOT NULL REFERENCES exa_copie (id) ON DELETE CASCADE,
    question_id     BIGINT NOT NULL REFERENCES exa_question (id) ON DELETE CASCADE,
    -- Reponse de l'eleve en JSON (choix, texte, nombre, paires, ordre, trous).
    valeur          TEXT,
    fichier_chemin  VARCHAR(255),
    fichier_nom     VARCHAR(255),
    -- Heure de l'appareil quand l'eleve a repondu (hors ligne, elle precede l'envoi).
    repondu_le      TIMESTAMPTZ,
    points          NUMERIC(6, 2),
    corrigee        BOOLEAN NOT NULL DEFAULT FALSE,
    commentaire     TEXT,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_exa_reponse UNIQUE (copie_id, question_id)
);

CREATE TABLE exa_incident (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    copie_id       BIGINT NOT NULL REFERENCES exa_copie (id) ON DELETE CASCADE,
    -- Cle tiree par l'appareil : un incident renvoye apres une coupure n'est compte qu'une fois.
    cle            VARCHAR(40) NOT NULL,
    type           VARCHAR(25) NOT NULL,
    survenu_le     TIMESTAMPTZ NOT NULL,
    detail         VARCHAR(255),
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_exa_incident_cle UNIQUE (copie_id, cle)
);
CREATE INDEX ix_exa_incident_copie ON exa_incident (copie_id, survenu_le);
