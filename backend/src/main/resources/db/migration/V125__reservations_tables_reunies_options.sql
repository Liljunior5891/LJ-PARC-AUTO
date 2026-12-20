-- Reservations : la table s'affiche « reservee » avant l'arrivee du client.
CREATE TABLE pdv_reservation (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT       NOT NULL REFERENCES entreprise (id),
    table_id      BIGINT       NOT NULL REFERENCES pdv_table (id),
    nom           VARCHAR(80)  NOT NULL,
    telephone     VARCHAR(30),
    couverts      INTEGER      NOT NULL,
    date_heure    TIMESTAMPTZ  NOT NULL,
    note          VARCHAR(255),
    statut        VARCHAR(20)  NOT NULL DEFAULT 'PREVUE',
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER,
    CONSTRAINT ck_pdv_reservation_couverts CHECK (couverts > 0),
    CONSTRAINT ck_pdv_reservation_statut CHECK (statut IN ('PREVUE', 'ARRIVEE', 'ABSENTE', 'ANNULEE'))
);
CREATE INDEX idx_pdv_reservation_date ON pdv_reservation (entreprise_id, date_heure);
CREATE INDEX idx_pdv_reservation_table ON pdv_reservation (table_id, date_heure) WHERE statut = 'PREVUE';

-- Tables reunies : une table jointe partage la commande ouverte sur une autre.
ALTER TABLE pdv_table ADD COLUMN commande_reunie_id BIGINT REFERENCES pdv_commande (id);
CREATE INDEX idx_pdv_table_commande_reunie ON pdv_table (commande_reunie_id) WHERE commande_reunie_id IS NOT NULL;

-- Cuisson, piment, supplements : des choix proposes pour les plats de certaines categories.
CREATE TABLE pdv_groupe_options (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT      NOT NULL REFERENCES entreprise (id),
    nom           VARCHAR(60) NOT NULL,
    choix_unique  BOOLEAN     NOT NULL,
    -- JSON : [{"libelle":"Oeuf","prix":200}]
    choix         TEXT        NOT NULL,
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER,
    CONSTRAINT uq_pdv_groupe_options UNIQUE (entreprise_id, nom)
);
CREATE TABLE pdv_groupe_options_categorie (
    groupe_id    BIGINT NOT NULL REFERENCES pdv_groupe_options (id) ON DELETE CASCADE,
    categorie_id BIGINT NOT NULL REFERENCES pdv_categorie (id),
    PRIMARY KEY (groupe_id, categorie_id)
);

-- Choix faits pour la ligne, figes avec leur prix ; ce prix est deja dans prix_unitaire.
ALTER TABLE pdv_ligne_commande ADD COLUMN options TEXT;
