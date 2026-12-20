-- Recettes du restaurant : un plat vendu sort ses ingredients du stock, a leur cout.
ALTER TABLE pdv_article ADD COLUMN ingredient BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE pdv_ingredient_plat (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT         NOT NULL REFERENCES entreprise (id),
    plat_id       BIGINT         NOT NULL REFERENCES pdv_article (id),
    ingredient_id BIGINT         NOT NULL REFERENCES pdv_article (id),
    -- Pour un plat, dans l'unite de stock de l'ingredient.
    quantite      NUMERIC(14, 3) NOT NULL,
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER,
    CONSTRAINT uq_pdv_ingredient_plat UNIQUE (plat_id, ingredient_id),
    CONSTRAINT ck_pdv_ingredient_plat_quantite CHECK (quantite > 0),
    CONSTRAINT ck_pdv_ingredient_plat_autre CHECK (plat_id <> ingredient_id)
);
CREATE INDEX idx_pdv_ingredient_plat_ingredient ON pdv_ingredient_plat (ingredient_id);

-- Ce qu'un plat envoye ou vendu a pris a chaque ingredient, manque compris.
CREATE TABLE pdv_consommation_ingredient (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT         NOT NULL REFERENCES entreprise (id),
    plat_id       BIGINT         NOT NULL REFERENCES pdv_article (id),
    ingredient_id BIGINT         NOT NULL REFERENCES pdv_article (id),
    source        VARCHAR(20)    NOT NULL,
    source_id     BIGINT         NOT NULL,
    lieu_id       BIGINT REFERENCES pdv_lieu_stock (id),
    quantite      NUMERIC(14, 3) NOT NULL,
    -- Part qui n'etait pas en stock : vendue quand meme, a regulariser.
    manque        NUMERIC(14, 3) NOT NULL DEFAULT 0,
    cout          NUMERIC(16, 2) NOT NULL DEFAULT 0,
    -- UTILISEE, PERDUE (plat annule apres le debut de la preparation), RENDUE (annule avant).
    etat          VARCHAR(10)    NOT NULL DEFAULT 'UTILISEE',
    date_sortie   TIMESTAMPTZ    NOT NULL,
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER,
    CONSTRAINT ck_pdv_consommation_source CHECK (source IN ('VENTE', 'LIGNE_COMMANDE')),
    CONSTRAINT ck_pdv_consommation_etat CHECK (etat IN ('UTILISEE', 'PERDUE', 'RENDUE'))
);
CREATE INDEX idx_pdv_consommation_source ON pdv_consommation_ingredient (source, source_id);
CREATE INDEX idx_pdv_consommation_date ON pdv_consommation_ingredient (entreprise_id, date_sortie);
