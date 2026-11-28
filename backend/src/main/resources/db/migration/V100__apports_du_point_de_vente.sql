-- Apports de fonds au point de vente : l'argent qu'un associe (ou un proche,
-- nom libre) met dans l'entreprise pour la faire tourner. Ni vente ni dette :
-- il n'entre pas dans le chiffre d'affaires ni dans le benefice, il augmente
-- l'argent de l'endroit ou il est verse.
--   BANQUE : compte de l'entreprise (journal de banque) ;
--   CAISSE : entree d'especes dans une session ouverte (journal de caisse) ;
--   COFFRE : coffre d'un gerant, avec le circuit des especes.
CREATE TABLE pdv_apport (
    id                  BIGSERIAL PRIMARY KEY,
    entreprise_id       BIGINT         NOT NULL REFERENCES entreprise (id),
    numero              VARCHAR(40)    NOT NULL,
    associe_id          BIGINT REFERENCES utilisateur (id),
    apporteur_nom       VARCHAR(150)   NOT NULL,
    montant             NUMERIC(16, 2) NOT NULL,
    date_apport         DATE           NOT NULL,
    mode_versement      VARCHAR(20)    NOT NULL,
    reference           VARCHAR(80),
    destination         VARCHAR(20)    NOT NULL,
    session_id          BIGINT REFERENCES pdv_session_caisse (id),
    mouvement_caisse_id BIGINT REFERENCES pdv_mouvement_caisse (id) ON DELETE SET NULL,
    coffre_id           BIGINT REFERENCES utilisateur (id),
    coffre_nom          VARCHAR(150),
    observations        VARCHAR(500),
    piece_chemin        VARCHAR(500),
    piece_nom           VARCHAR(255),
    piece_type          VARCHAR(100),
    statut              VARCHAR(20)    NOT NULL DEFAULT 'VALIDE',
    auteur_nom          VARCHAR(150)   NOT NULL,
    enregistre_le       TIMESTAMPTZ    NOT NULL,
    annule_le           TIMESTAMPTZ,
    annule_par_nom      VARCHAR(150),
    motif_annulation    VARCHAR(500),
    cree_le             TIMESTAMPTZ,
    cree_par            VARCHAR(100),
    modifie_le          TIMESTAMPTZ,
    modifie_par         VARCHAR(100),
    version             INTEGER,
    CONSTRAINT uk_pdv_apport_numero UNIQUE (entreprise_id, numero),
    CONSTRAINT ck_pdv_apport_montant CHECK (montant > 0),
    CONSTRAINT ck_pdv_apport_statut CHECK (statut IN ('VALIDE', 'ANNULE')),
    CONSTRAINT ck_pdv_apport_mode CHECK (mode_versement IN ('ESPECES', 'VIREMENT', 'MOBILE_MONEY', 'CHEQUE')),
    CONSTRAINT ck_pdv_apport_destination CHECK (
        (destination = 'BANQUE' AND session_id IS NULL AND coffre_id IS NULL)
        OR (destination = 'CAISSE' AND mode_versement = 'ESPECES' AND session_id IS NOT NULL AND coffre_id IS NULL)
        OR (destination = 'COFFRE' AND mode_versement = 'ESPECES' AND coffre_id IS NOT NULL AND session_id IS NULL))
);
CREATE INDEX idx_pdv_apport_date ON pdv_apport (entreprise_id, date_apport DESC, id DESC);
CREATE INDEX idx_pdv_apport_coffre ON pdv_apport (coffre_id) WHERE destination = 'COFFRE';
