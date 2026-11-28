-- Cout d'achat par lot (premier entre, premier sorti) dans le point de vente.
--
-- Un lot est une couche de cout du stock pas encore vendu : chaque entree
-- (reception, stock initial, inventaire en plus) en cree un, a son cout.
-- Une vente consomme les lots les plus anciens des l'encaissement, y compris
-- la part remise plus tard au client : son cout est fige a la date de la vente.
-- Somme des restes des lots = stock actuel - stock reserve.
CREATE TABLE pdv_lot_stock (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT         NOT NULL REFERENCES entreprise (id),
    article_id        BIGINT         NOT NULL REFERENCES pdv_article (id),
    date_entree       TIMESTAMPTZ    NOT NULL,
    origine           VARCHAR(20)    NOT NULL,
    reference         VARCHAR(255),
    cout_unitaire     NUMERIC(18, 4),
    quantite_initiale NUMERIC(14, 3) NOT NULL,
    quantite_restante NUMERIC(14, 3) NOT NULL,
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT ck_pdv_lot_origine CHECK (origine IN ('STOCK_EXISTANT', 'ENTREE', 'INVENTAIRE', 'RETOUR')),
    CONSTRAINT ck_pdv_lot_quantites CHECK (quantite_restante >= 0 AND quantite_initiale >= 0)
);
CREATE INDEX idx_pdv_lot_ouverts ON pdv_lot_stock (article_id, date_entree, id) WHERE quantite_restante > 0;
CREATE INDEX idx_pdv_lot_entreprise ON pdv_lot_stock (entreprise_id, article_id);

-- Ce qu'une vente, une ligne de commande de table ou une sortie a pris a
-- chaque lot, pour le remettre au bon cout en cas d'annulation. Sans lot :
-- vendu au-dela du stock (vente sur arrivage, hors ligne), au dernier cout
-- connu ; une reception a decouvert vient le couvrir quand elle arrive.
CREATE TABLE pdv_sortie_lot (
    id            BIGSERIAL PRIMARY KEY,
    entreprise_id BIGINT         NOT NULL REFERENCES entreprise (id),
    article_id    BIGINT         NOT NULL REFERENCES pdv_article (id),
    lot_id        BIGINT REFERENCES pdv_lot_stock (id),
    source        VARCHAR(20)    NOT NULL,
    source_id     BIGINT         NOT NULL,
    quantite      NUMERIC(14, 3) NOT NULL,
    cout_unitaire NUMERIC(18, 4),
    a_couvrir     BOOLEAN        NOT NULL DEFAULT FALSE,
    date_sortie   TIMESTAMPTZ    NOT NULL,
    cree_le       TIMESTAMPTZ,
    cree_par      VARCHAR(100),
    modifie_le    TIMESTAMPTZ,
    modifie_par   VARCHAR(100),
    version       INTEGER,
    CONSTRAINT ck_pdv_sortie_lot_source CHECK (source IN ('VENTE', 'LIGNE_COMMANDE', 'MOUVEMENT')),
    CONSTRAINT ck_pdv_sortie_lot_quantite CHECK (quantite > 0)
);
CREATE INDEX idx_pdv_sortie_lot_source ON pdv_sortie_lot (source, source_id, article_id);
CREATE INDEX idx_pdv_sortie_lot_a_couvrir ON pdv_sortie_lot (article_id, date_sortie, id) WHERE a_couvrir;
CREATE INDEX idx_pdv_sortie_lot_lot ON pdv_sortie_lot (lot_id);

-- Le cout unitaire d'une ligne vient d'un melange de lots (100 a 1 200 et 50 a
-- 1 225 font 1 208,333333) : six decimales pour que quantite x cout retombe juste.
ALTER TABLE pdv_ligne_vente ALTER COLUMN prix_achat TYPE NUMERIC(20, 6);
ALTER TABLE pdv_ligne_commande ALTER COLUMN prix_achat TYPE NUMERIC(20, 6);

-- Le stock deja en magasin devient le lot de depart, au cout d'achat de la fiche.
INSERT INTO pdv_lot_stock (entreprise_id, article_id, date_entree, origine, reference, cout_unitaire,
                           quantite_initiale, quantite_restante, cree_le, cree_par, version)
SELECT a.entreprise_id, a.id, now(), 'STOCK_EXISTANT', 'Stock existant au passage au cout par lot', a.prix_achat,
       a.stock_actuel - a.stock_reserve, a.stock_actuel - a.stock_reserve, now(), 'systeme', 0
FROM pdv_article a
WHERE a.suivi_stock AND a.stock_actuel - a.stock_reserve > 0;

-- Reservations au-dela du stock (vente sur arrivage) : a couvrir par la prochaine reception.
INSERT INTO pdv_sortie_lot (entreprise_id, article_id, source, source_id, quantite, cout_unitaire, a_couvrir,
                            date_sortie, cree_le, cree_par, version)
SELECT a.entreprise_id, a.id, 'MOUVEMENT', 0, a.stock_reserve - a.stock_actuel, a.prix_achat, TRUE,
       now(), now(), 'systeme', 0
FROM pdv_article a
WHERE a.suivi_stock AND a.stock_reserve - a.stock_actuel > 0;
