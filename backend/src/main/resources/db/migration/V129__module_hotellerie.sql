-- =============================================================================
-- V129 : module « Hotellerie ».
--
-- Types de chambre et tarifs (prix de la nuit, du week-end, saisons), chambres
-- et leur etat de menage, reservations et sejours (une reservation = une
-- chambre), extras et encaissements du sejour, taches de menage et de
-- maintenance, reservation en ligne avec acompte PayGate.
-- Le restaurant (caisse PDV) peut mettre une vente « sur la chambre » :
-- pdv_vente.sejour_id ; la Flotte, une location (htl_extra.location_id).
-- Profils RECEPTIONNISTE et GOUVERNANTE.
-- =============================================================================

ALTER TABLE utilisateur_role DROP CONSTRAINT IF EXISTS ck_utilisateur_role_valeur;
ALTER TABLE utilisateur_role ADD CONSTRAINT ck_utilisateur_role_valeur
    CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR', 'GERANT', 'CAISSIER',
                    'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE',
                    'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE',
                    'PROF', 'SURVEILLANT', 'CORRECTEUR', 'RESPONSABLE_RH', 'COMPTABLE', 'SECRETARIAT_ECOLE',
                    'RECEPTIONNISTE', 'GOUVERNANTE'));

INSERT INTO abo_formule_prix (formule_id, module, prix_mensuel)
SELECT p.formule_id, 'HOTEL', p.prix_mensuel
FROM abo_formule_prix p
WHERE p.module = 'ECOLE'
ON CONFLICT (formule_id, module) DO NOTHING;

CREATE TABLE htl_reglage (
    id                     BIGSERIAL PRIMARY KEY,
    entreprise_id          BIGINT NOT NULL REFERENCES entreprise (id),
    -- NOTE_CHAMBRE : restaurant et vehicules mis sur la chambre, regles au depart ; SEPARE : chacun encaisse.
    mode_extras            VARCHAR(20) NOT NULL DEFAULT 'NOTE_CHAMBRE',
    heure_arrivee          TIME NOT NULL DEFAULT '14:00',
    heure_depart           TIME NOT NULL DEFAULT '12:00',
    -- Taxe de sejour par nuit et par adulte (0 : aucune).
    taxe_sejour            NUMERIC(12, 2) NOT NULL DEFAULT 0,
    reservation_en_ligne   BOOLEAN NOT NULL DEFAULT FALSE,
    code_public            VARCHAR(12),
    acompte_pourcent       NUMERIC(5, 2) NOT NULL DEFAULT 30,
    paiement_arrivee       BOOLEAN NOT NULL DEFAULT TRUE,
    description_publique   VARCHAR(1000),
    telephone_public       VARCHAR(30),
    notifier_clients       BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_htl_reglage UNIQUE (entreprise_id),
    CONSTRAINT ck_htl_reglage_mode CHECK (mode_extras IN ('NOTE_CHAMBRE', 'SEPARE')),
    CONSTRAINT ck_htl_reglage_acompte CHECK (acompte_pourcent BETWEEN 0 AND 100)
);
CREATE UNIQUE INDEX uk_htl_reglage_code ON htl_reglage (code_public) WHERE code_public IS NOT NULL;

CREATE TABLE htl_type_chambre (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    nom             VARCHAR(80) NOT NULL,
    description     VARCHAR(500),
    capacite        INTEGER NOT NULL DEFAULT 2,
    prix_nuit       NUMERIC(14, 2) NOT NULL,
    -- Nuits du vendredi et du samedi ; vide : prix de la nuit.
    prix_weekend    NUMERIC(14, 2),
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_htl_type_prix CHECK (prix_nuit >= 0 AND (prix_weekend IS NULL OR prix_weekend >= 0) AND capacite > 0)
);

-- Saison : prix de la nuit entre deux dates, pour un type ou pour tous.
CREATE TABLE htl_saison (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    nom             VARCHAR(80) NOT NULL,
    debut           DATE NOT NULL,
    fin             DATE NOT NULL,
    type_id         BIGINT REFERENCES htl_type_chambre (id),
    prix_nuit       NUMERIC(14, 2) NOT NULL,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_htl_saison CHECK (fin >= debut AND prix_nuit >= 0)
);

CREATE TABLE htl_chambre (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(20) NOT NULL,
    type_id         BIGINT NOT NULL REFERENCES htl_type_chambre (id),
    etage           VARCHAR(20),
    etat            VARCHAR(20) NOT NULL DEFAULT 'PROPRE',
    note            VARCHAR(255),
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_htl_chambre UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_htl_chambre_etat CHECK (etat IN ('PROPRE', 'SALE', 'EN_NETTOYAGE', 'HORS_SERVICE'))
);

CREATE TABLE htl_reservation (
    id                  BIGSERIAL PRIMARY KEY,
    entreprise_id       BIGINT NOT NULL REFERENCES entreprise (id),
    numero              VARCHAR(40) NOT NULL,
    chambre_id          BIGINT NOT NULL REFERENCES htl_chambre (id),
    arrivee             DATE NOT NULL,
    depart              DATE NOT NULL,
    adultes             INTEGER NOT NULL DEFAULT 1,
    enfants             INTEGER NOT NULL DEFAULT 0,
    client_nom          VARCHAR(150) NOT NULL,
    telephone           VARCHAR(30),
    email               VARCHAR(150),
    nationalite         VARCHAR(60),
    piece_type          VARCHAR(40),
    piece_numero        VARCHAR(60),
    -- EN_ATTENTE_PAIEMENT (en ligne, acompte demande), CONFIRMEE, EN_COURS (arrive), TERMINEE, ANNULEE, NO_SHOW.
    statut              VARCHAR(25) NOT NULL DEFAULT 'CONFIRMEE',
    origine             VARCHAR(15) NOT NULL DEFAULT 'RECEPTION',
    -- Hebergement fige a la reservation (recalcule si les dates changent).
    montant_nuits       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    -- Taxe de sejour figee avec les nuits (reglage x nuits x adultes).
    montant_taxe        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    remise              NUMERIC(14, 2) NOT NULL DEFAULT 0,
    -- Extras figes au depart (pour la comptabilite).
    montant_extras      NUMERIC(14, 2) NOT NULL DEFAULT 0,
    note                VARCHAR(500),
    arrive_le           TIMESTAMPTZ,
    parti_le            TIMESTAMPTZ,
    facture_numero      VARCHAR(40),
    motif_annulation    VARCHAR(255),
    jeton_empreinte     VARCHAR(64),
    paygate_identifiant VARCHAR(40),
    reseau              VARCHAR(10),
    telephone_paiement  VARCHAR(30),
    acompte_demande     NUMERIC(14, 2),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_htl_reservation_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_htl_reservation_dates CHECK (depart > arrivee),
    CONSTRAINT ck_htl_reservation_statut CHECK (statut IN ('EN_ATTENTE_PAIEMENT', 'CONFIRMEE', 'EN_COURS', 'TERMINEE', 'ANNULEE', 'NO_SHOW')),
    CONSTRAINT ck_htl_reservation_origine CHECK (origine IN ('RECEPTION', 'EN_LIGNE'))
);
CREATE INDEX ix_htl_reservation_chambre ON htl_reservation (chambre_id, arrivee, depart);
CREATE INDEX ix_htl_reservation_dates ON htl_reservation (entreprise_id, arrivee, depart);
CREATE UNIQUE INDEX uk_htl_reservation_paygate ON htl_reservation (paygate_identifiant) WHERE paygate_identifiant IS NOT NULL;

-- Prestations proposees a la reception (minibar, blanchisserie, transfert...).
CREATE TABLE htl_prestation (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    nom             VARCHAR(100) NOT NULL,
    prix            NUMERIC(14, 2) NOT NULL,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_htl_prestation_prix CHECK (prix >= 0)
);

-- Extra mis sur la note du sejour ; location_id : location de la Flotte.
CREATE TABLE htl_extra (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    reservation_id  BIGINT NOT NULL REFERENCES htl_reservation (id),
    date_extra      DATE NOT NULL,
    libelle         VARCHAR(150) NOT NULL,
    quantite        NUMERIC(10, 2) NOT NULL DEFAULT 1,
    prix_unitaire   NUMERIC(14, 2) NOT NULL,
    montant         NUMERIC(14, 2) NOT NULL,
    location_id     BIGINT REFERENCES location (id),
    statut          VARCHAR(10) NOT NULL DEFAULT 'VALIDE',
    auteur          VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_htl_extra CHECK (quantite > 0 AND prix_unitaire >= 0 AND statut IN ('VALIDE', 'ANNULE'))
);
CREATE INDEX ix_htl_extra_reservation ON htl_extra (reservation_id);
CREATE UNIQUE INDEX uk_htl_extra_location ON htl_extra (location_id) WHERE location_id IS NOT NULL AND statut = 'VALIDE';

CREATE TABLE htl_paiement (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(40) NOT NULL,
    reservation_id  BIGINT NOT NULL REFERENCES htl_reservation (id),
    montant         NUMERIC(14, 2) NOT NULL,
    date_paiement   DATE NOT NULL,
    mode            VARCHAR(20) NOT NULL,
    reference       VARCHAR(80),
    auteur          VARCHAR(150),
    statut          VARCHAR(10) NOT NULL DEFAULT 'VALIDE',
    annule_le       TIMESTAMPTZ,
    annule_par      VARCHAR(150),
    motif_annulation VARCHAR(255),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_htl_paiement_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_htl_paiement CHECK (montant > 0 AND mode IN ('ESPECES', 'MOBILE_MONEY', 'CARTE', 'VIREMENT', 'CHEQUE')
        AND statut IN ('VALIDE', 'ANNULE'))
);
CREATE INDEX ix_htl_paiement_reservation ON htl_paiement (reservation_id);

-- Taches de menage et de maintenance.
CREATE TABLE htl_tache (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    chambre_id      BIGINT NOT NULL REFERENCES htl_chambre (id),
    type            VARCHAR(15) NOT NULL,
    description     VARCHAR(500),
    statut          VARCHAR(10) NOT NULL DEFAULT 'A_FAIRE',
    assignee        VARCHAR(150),
    faite_le        TIMESTAMPTZ,
    faite_par       VARCHAR(150),
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT ck_htl_tache CHECK (type IN ('MENAGE', 'MAINTENANCE') AND statut IN ('A_FAIRE', 'EN_COURS', 'FAITE'))
);
CREATE INDEX ix_htl_tache_ouverte ON htl_tache (entreprise_id, statut);

-- Vente du restaurant mise sur la note d'un sejour.
ALTER TABLE pdv_vente ADD COLUMN sejour_id BIGINT REFERENCES htl_reservation (id);
CREATE INDEX ix_pdv_vente_sejour ON pdv_vente (sejour_id) WHERE sejour_id IS NOT NULL;
