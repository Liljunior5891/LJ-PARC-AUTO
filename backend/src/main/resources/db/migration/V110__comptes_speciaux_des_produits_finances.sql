-- =============================================================================
-- V110 : comptes speciaux des produits finances par des associes.
--
-- La marchandise appartient a l'entreprise, mais l'argent qui sert a l'acheter
-- vient d'associes. Chaque groupe de produits finances (des categories entieres
-- et des produits) a un compte special, virtuel : l'argent reste dans la
-- tresorerie de l'entreprise, le compte n'en suit que l'affectation.
--
--   + apports des financeurs destines a ces produits (pdv_apport.compte_special_id)
--   + capital d'ouverture et affectations de l'entreprise (ecritures manuelles)
--   + cout d'achat des ventes de ces produits, au fur et a mesure de l'encaissement
--   - stock repris a l'entree d'un produit dans le compte (ecriture automatique)
--   + stock rendu a l'entreprise quand un produit en sort (rachat au cout)
--   - achats de ces produits (etape suivante)
--
-- La marge ne passe pas par le compte : elle reste partagee selon les taux de
-- part de marge (pdv_associe_part). Le taux de financement de chaque associe dit
-- quelle part du capital lui revient ; le reste revient a l'entreprise.
-- =============================================================================

CREATE TABLE pdv_compte_special (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT       NOT NULL REFERENCES entreprise (id),
    nom            VARCHAR(120) NOT NULL,
    note           VARCHAR(500),
    ouvert_le      TIMESTAMPTZ  NOT NULL,
    actif          BOOLEAN      NOT NULL DEFAULT TRUE,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_pdv_compte_special_nom UNIQUE (entreprise_id, nom)
);

-- Produits et categories du compte. Une ligne n'est jamais effacee : un retrait
-- la ferme (retire_le), pour que les ventes passees restent au bon compte.
CREATE TABLE pdv_compte_special_perimetre (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT      NOT NULL REFERENCES entreprise (id),
    compte_id      BIGINT      NOT NULL REFERENCES pdv_compte_special (id),
    article_id     BIGINT REFERENCES pdv_article (id),
    categorie_id   BIGINT REFERENCES pdv_categorie (id),
    ajoute_le      TIMESTAMPTZ NOT NULL,
    retire_le      TIMESTAMPTZ,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT ck_pdv_compte_special_perimetre_cible CHECK ((article_id IS NULL) <> (categorie_id IS NULL)),
    CONSTRAINT ck_pdv_compte_special_perimetre_dates CHECK (retire_le IS NULL OR retire_le >= ajoute_le)
);
-- Un produit (ou une categorie) n'est que dans un seul compte a la fois.
CREATE UNIQUE INDEX uk_pdv_compte_special_article ON pdv_compte_special_perimetre (entreprise_id, article_id)
    WHERE article_id IS NOT NULL AND retire_le IS NULL;
CREATE UNIQUE INDEX uk_pdv_compte_special_categorie ON pdv_compte_special_perimetre (entreprise_id, categorie_id)
    WHERE categorie_id IS NOT NULL AND retire_le IS NULL;
CREATE INDEX idx_pdv_compte_special_perimetre ON pdv_compte_special_perimetre (compte_id);

-- Associes qui financent le compte, avec leur taux de financement.
CREATE TABLE pdv_compte_special_financeur (
    id               BIGSERIAL PRIMARY KEY,
    entreprise_id    BIGINT        NOT NULL REFERENCES entreprise (id),
    compte_id        BIGINT        NOT NULL REFERENCES pdv_compte_special (id),
    associe_id       BIGINT        NOT NULL REFERENCES utilisateur (id),
    taux_financement NUMERIC(5, 2) NOT NULL,
    cree_le          TIMESTAMPTZ,
    cree_par         VARCHAR(100),
    modifie_le       TIMESTAMPTZ,
    modifie_par      VARCHAR(100),
    version          INTEGER,
    CONSTRAINT uk_pdv_compte_special_financeur UNIQUE (compte_id, associe_id),
    CONSTRAINT ck_pdv_compte_special_financeur_taux CHECK (taux_financement > 0 AND taux_financement <= 100)
);

-- Ecritures du compte autres que les apports et les ventes.
--   OUVERTURE    : capital deja engage par un financeur avant l'ouverture du compte (credit)
--   AFFECTATION  : argent de l'entreprise affecte au compte (credit, financeur = entreprise)
--   STOCK_REPRIS : stock deja en magasin a l'entree d'un produit, au cout d'achat (debit)
--   STOCK_RENDU  : stock d'un produit qui sort du compte, rachete au cout par l'entreprise (credit)
CREATE TABLE pdv_compte_special_ecriture (
    id                BIGSERIAL PRIMARY KEY,
    entreprise_id     BIGINT         NOT NULL REFERENCES entreprise (id),
    compte_id         BIGINT         NOT NULL REFERENCES pdv_compte_special (id),
    numero            VARCHAR(40)    NOT NULL,
    type              VARCHAR(20)    NOT NULL,
    -- Financeur concerne (OUVERTURE) ; nul = l'entreprise.
    associe_id        BIGINT REFERENCES utilisateur (id),
    financeur_nom     VARCHAR(150),
    perimetre_id      BIGINT REFERENCES pdv_compte_special_perimetre (id),
    -- Credit positif, debit negatif.
    montant           NUMERIC(16, 2) NOT NULL,
    date_ecriture     TIMESTAMPTZ    NOT NULL,
    libelle           VARCHAR(255)   NOT NULL,
    statut            VARCHAR(20)    NOT NULL DEFAULT 'VALIDE',
    auteur_nom        VARCHAR(150)   NOT NULL,
    annule_le         TIMESTAMPTZ,
    annule_par_nom    VARCHAR(150),
    motif_annulation  VARCHAR(500),
    cree_le           TIMESTAMPTZ,
    cree_par          VARCHAR(100),
    modifie_le        TIMESTAMPTZ,
    modifie_par       VARCHAR(100),
    version           INTEGER,
    CONSTRAINT uk_pdv_compte_special_ecriture_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_pdv_compte_special_ecriture_type CHECK (type IN ('OUVERTURE', 'AFFECTATION', 'STOCK_REPRIS', 'STOCK_RENDU')),
    CONSTRAINT ck_pdv_compte_special_ecriture_statut CHECK (statut IN ('VALIDE', 'ANNULE')),
    CONSTRAINT ck_pdv_compte_special_ecriture_sens CHECK (
        (type IN ('OUVERTURE', 'AFFECTATION', 'STOCK_RENDU') AND montant >= 0)
        OR (type = 'STOCK_REPRIS' AND montant <= 0))
);
CREATE INDEX idx_pdv_compte_special_ecriture ON pdv_compte_special_ecriture (compte_id, date_ecriture);

-- Un apport d'associe peut etre destine a un compte special.
ALTER TABLE pdv_apport ADD COLUMN compte_special_id BIGINT REFERENCES pdv_compte_special (id);
CREATE INDEX idx_pdv_apport_compte_special ON pdv_apport (compte_special_id) WHERE compte_special_id IS NOT NULL;
