-- Ecole, gestion complete : pointage par badge, certificats, preinscription et paiement en ligne,
-- cahier de texte, cantine et transport, bibliotheque.

ALTER TABLE ecl_reglage
    -- Heure attendue quand la classe n'a pas d'emploi du temps.
    ADD COLUMN heure_entree           TIME NOT NULL DEFAULT '07:30',
    ADD COLUMN tolerance_minutes      INTEGER NOT NULL DEFAULT 5,
    -- Message au parent a chaque arrivee et sortie (les retards suivent notifier_absences).
    ADD COLUMN notifier_pointages     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN paiement_en_ligne      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN preinscription_en_ligne BOOLEAN NOT NULL DEFAULT FALSE,
    -- Au bas des certificats : « Fait a <ville> », puis le signataire.
    ADD COLUMN signataire             VARCHAR(150),
    ADD COLUMN ville                  VARCHAR(80),
    ADD CONSTRAINT ck_ecl_reglage_tolerance CHECK (tolerance_minutes BETWEEN 0 AND 120);

-- ------------------------------------------------------------------ pointage
CREATE TABLE ecl_pointage (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    eleve_id        BIGINT REFERENCES exa_eleve (id) ON DELETE CASCADE,
    utilisateur_id  BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    badge_id        BIGINT REFERENCES ecl_badge (id) ON DELETE CASCADE,
    classe_id       BIGINT REFERENCES exa_classe (id),
    jour            DATE NOT NULL,
    heure           TIME NOT NULL,
    sens            VARCHAR(6) NOT NULL,
    retard_minutes  INTEGER NOT NULL DEFAULT 0,
    saisi_par       VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_pointage_sens CHECK (sens IN ('ENTREE', 'SORTIE')),
    CONSTRAINT ck_ecl_pointage_personne CHECK (num_nonnulls(eleve_id, utilisateur_id, badge_id) = 1)
);
CREATE INDEX ix_ecl_pointage_jour ON ecl_pointage (entreprise_id, etablissement_id, jour);
CREATE INDEX ix_ecl_pointage_eleve ON ecl_pointage (eleve_id, jour);

-- ------------------------------------------------------------------ certificats et attestations
CREATE TABLE ecl_document (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(30) NOT NULL,
    type            VARCHAR(25) NOT NULL,
    inscription_id  BIGINT NOT NULL REFERENCES ecl_inscription (id),
    delivre_le      DATE NOT NULL,
    delivre_par     VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_document UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_ecl_document_type CHECK (type IN ('CERTIFICAT_SCOLARITE', 'ATTESTATION_INSCRIPTION', 'RELEVE_NOTES'))
);
CREATE INDEX ix_ecl_document_inscription ON ecl_document (inscription_id);

-- ------------------------------------------------------------------ preinscription en ligne
CREATE TABLE ecl_preinscription (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    numero          VARCHAR(30) NOT NULL,
    nom             VARCHAR(80) NOT NULL,
    prenom          VARCHAR(80),
    sexe            VARCHAR(1),
    date_naissance  DATE,
    nom_parent      VARCHAR(120) NOT NULL,
    telephone_parent VARCHAR(30) NOT NULL,
    ecole_origine   VARCHAR(150),
    message         VARCHAR(500),
    statut          VARCHAR(10) NOT NULL DEFAULT 'ATTENTE',
    motif_refus     VARCHAR(255),
    inscription_id  BIGINT REFERENCES ecl_inscription (id),
    traite_par      VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_preinscription UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_ecl_preinscription_statut CHECK (statut IN ('ATTENTE', 'ACCEPTEE', 'REFUSEE'))
);
CREATE INDEX ix_ecl_preinscription_statut ON ecl_preinscription (entreprise_id, etablissement_id, statut);

CREATE TABLE ecl_preinscription_piece (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    preinscription_id BIGINT NOT NULL REFERENCES ecl_preinscription (id) ON DELETE CASCADE,
    nom             VARCHAR(200) NOT NULL,
    chemin          VARCHAR(300) NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER
);
CREATE INDEX ix_ecl_preinscription_piece ON ecl_preinscription_piece (preinscription_id);

-- ------------------------------------------------------------------ paiement mobile money du parent
CREATE TABLE ecl_paiement_en_ligne (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    identifiant     VARCHAR(40) NOT NULL,
    inscription_id  BIGINT NOT NULL REFERENCES ecl_inscription (id),
    parent_id       BIGINT REFERENCES ecl_parent (id) ON DELETE SET NULL,
    payeur          VARCHAR(150),
    montant         NUMERIC(14, 2) NOT NULL,
    telephone       VARCHAR(20) NOT NULL,
    reseau          VARCHAR(10) NOT NULL,
    statut          VARCHAR(10) NOT NULL DEFAULT 'ATTENTE',
    paiement_id     BIGINT REFERENCES ecl_paiement (id),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_paiement_en_ligne UNIQUE (identifiant),
    CONSTRAINT ck_ecl_paiement_en_ligne_montant CHECK (montant > 0),
    CONSTRAINT ck_ecl_paiement_en_ligne_statut CHECK (statut IN ('ATTENTE', 'PAYE', 'ECHOUE')),
    -- Paye : le recu de scolarite existe toujours.
    CONSTRAINT ck_ecl_paiement_en_ligne_recu CHECK ((statut = 'PAYE') = (paiement_id IS NOT NULL))
);
CREATE INDEX ix_ecl_paiement_en_ligne_inscription ON ecl_paiement_en_ligne (inscription_id);
CREATE INDEX ix_ecl_paiement_en_ligne_attente ON ecl_paiement_en_ligne (statut) WHERE statut = 'ATTENTE';

-- ------------------------------------------------------------------ cahier de texte
CREATE TABLE ecl_cahier (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id       BIGINT NOT NULL REFERENCES exa_classe (id),
    matiere_id      BIGINT NOT NULL REFERENCES exa_matiere (id),
    date_cours      DATE NOT NULL,
    lecon           VARCHAR(2000) NOT NULL,
    devoirs         VARCHAR(2000),
    devoirs_pour    DATE,
    auteur          VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER
);
CREATE INDEX ix_ecl_cahier_classe ON ecl_cahier (entreprise_id, classe_id, date_cours);

-- ------------------------------------------------------------------ cantine, transport et autres services payants
CREATE TABLE ecl_service (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    type            VARCHAR(10) NOT NULL,
    nom             VARCHAR(100) NOT NULL,
    -- Menu, itineraire, chauffeur, horaires.
    details         VARCHAR(500),
    montant         NUMERIC(14, 2) NOT NULL,
    -- Vrai : montant du chaque mois ; faux : une seule fois.
    mensuel         BOOLEAN NOT NULL DEFAULT TRUE,
    capacite        INTEGER,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_service_type CHECK (type IN ('CANTINE', 'TRANSPORT', 'AUTRE')),
    CONSTRAINT ck_ecl_service_montant CHECK (montant >= 0 AND (capacite IS NULL OR capacite > 0))
);

CREATE TABLE ecl_abonnement (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    service_id      BIGINT NOT NULL REFERENCES ecl_service (id),
    inscription_id  BIGINT NOT NULL REFERENCES ecl_inscription (id),
    debut           DATE NOT NULL,
    fin             DATE NOT NULL,
    -- Tarif du jour de l'abonnement : un changement de prix ne touche que les suivants.
    montant         NUMERIC(14, 2) NOT NULL,
    mensuel         BOOLEAN NOT NULL,
    arret           VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_abonnement UNIQUE (service_id, inscription_id),
    CONSTRAINT ck_ecl_abonnement_dates CHECK (fin >= debut AND montant >= 0)
);
CREATE INDEX ix_ecl_abonnement_inscription ON ecl_abonnement (inscription_id);

-- ------------------------------------------------------------------ bibliotheque
CREATE TABLE ecl_livre (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    etablissement_id BIGINT NOT NULL REFERENCES exa_etablissement (id),
    titre           VARCHAR(200) NOT NULL,
    auteur          VARCHAR(150),
    reference       VARCHAR(50),
    rayon           VARCHAR(80),
    exemplaires     INTEGER NOT NULL DEFAULT 1,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_livre_exemplaires CHECK (exemplaires >= 0)
);
CREATE INDEX ix_ecl_livre_etablissement ON ecl_livre (entreprise_id, etablissement_id);

CREATE TABLE ecl_emprunt (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    livre_id        BIGINT NOT NULL REFERENCES ecl_livre (id),
    eleve_id        BIGINT NOT NULL REFERENCES exa_eleve (id),
    emprunte_le     DATE NOT NULL,
    retour_prevu    DATE NOT NULL,
    rendu_le        DATE,
    perdu           BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_ecl_emprunt_dates CHECK (retour_prevu >= emprunte_le)
);
-- Un eleve n'a pas deux fois le meme livre.
CREATE UNIQUE INDEX uk_ecl_emprunt_en_cours ON ecl_emprunt (livre_id, eleve_id) WHERE rendu_le IS NULL;
CREATE INDEX ix_ecl_emprunt_livre ON ecl_emprunt (entreprise_id, livre_id);
