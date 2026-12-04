-- Commerce general : retour de marchandise deja livree, en vue d'un echange.
-- Le caissier saisit, le gerant valide : la vente est corrigee, la marchandise revient
-- en stock (ou sort en perte si abimee), la valeur diminue la dette puis devient un avoir
-- sur le compte du client.
CREATE TABLE pdv_retour_client (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    numero          VARCHAR(40) NOT NULL,
    vente_id        BIGINT NOT NULL REFERENCES pdv_vente (id),
    client_id       BIGINT NOT NULL REFERENCES pdv_client (id),
    lieu_id         BIGINT REFERENCES pdv_lieu_stock (id),
    date_retour     TIMESTAMPTZ NOT NULL,
    auteur_id       BIGINT NOT NULL,
    auteur_nom      VARCHAR(150) NOT NULL,
    motif           VARCHAR(255) NOT NULL,
    montant_brut    NUMERIC(16, 2) NOT NULL,
    montant         NUMERIC(16, 2) NOT NULL,
    montant_deduit  NUMERIC(16, 2) NOT NULL DEFAULT 0,
    montant_avoir   NUMERIC(16, 2) NOT NULL DEFAULT 0,
    statut          VARCHAR(20) NOT NULL DEFAULT 'EN_ATTENTE',
    traite_par      VARCHAR(150),
    traite_le       TIMESTAMPTZ,
    motif_refus     VARCHAR(255),
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_pdv_retour_client_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_pdv_retour_client_statut CHECK (statut IN ('EN_ATTENTE', 'VALIDE', 'REFUSE', 'ANNULE')),
    CONSTRAINT ck_pdv_retour_client_montants CHECK (montant >= 0 AND montant_deduit >= 0 AND montant_avoir >= 0)
);
CREATE INDEX ix_pdv_retour_client_vente ON pdv_retour_client (vente_id);
CREATE INDEX ix_pdv_retour_client_client ON pdv_retour_client (client_id, statut);
CREATE INDEX ix_pdv_retour_client_statut ON pdv_retour_client (statut, date_retour);

CREATE TABLE pdv_ligne_retour_client (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    retour_id       BIGINT NOT NULL REFERENCES pdv_retour_client (id) ON DELETE CASCADE,
    ligne_vente_id  BIGINT NOT NULL REFERENCES pdv_ligne_vente (id),
    quantite        NUMERIC(14, 3) NOT NULL,
    quantite_base   NUMERIC(14, 3),
    etat            VARCHAR(10) NOT NULL DEFAULT 'BON',
    remise          NUMERIC(16, 2) NOT NULL,
    total           NUMERIC(16, 2) NOT NULL,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT ck_pdv_ligne_retour_quantite CHECK (quantite > 0),
    CONSTRAINT ck_pdv_ligne_retour_etat CHECK (etat IN ('BON', 'ABIME'))
);
CREATE INDEX ix_pdv_ligne_retour_ligne ON pdv_ligne_retour_client (ligne_vente_id);

-- Delai d'echange (7 jours par defaut ; 0 : sans limite). Le retour reste une faveur accordee
-- a certains clients : la mention imprimee reste celle de non-reprise des marchandises.
ALTER TABLE pdv_reglage_materiaux ADD COLUMN delai_echange_jours INTEGER NOT NULL DEFAULT 7;
