-- =============================================================================
-- V116 : Nova Examen sans internet.
--
-- Avant l'examen, l'appareil de l'eleve telecharge son sujet (ordre des questions
-- tire a ce moment-la), chiffre. Le surveillant donne en salle le code de depart
-- qui l'ouvre, sans serveur. Des codes de prolongation, imprimables, rendent le
-- temps perdu (coupure de courant). La copie n'est creee sur le serveur qu'au
-- demarrage : en ligne comme aujourd'hui, ou au retour du reseau.
-- =============================================================================

ALTER TABLE exa_examen
    ADD COLUMN code_depart         VARCHAR(10),
    ADD COLUMN sel_hors_ligne      VARCHAR(44),
    ADD COLUMN cle_hors_ligne      VARCHAR(44),
    ADD COLUMN codes_prolongation  TEXT;

CREATE TABLE exa_preparation (
    id               BIGSERIAL PRIMARY KEY,
    entreprise_id    BIGINT NOT NULL REFERENCES entreprise (id),
    examen_id        BIGINT NOT NULL REFERENCES exa_examen (id) ON DELETE CASCADE,
    eleve_id         BIGINT NOT NULL REFERENCES exa_eleve (id) ON DELETE CASCADE,
    ordre_questions  TEXT NOT NULL,
    ordre_choix      TEXT NOT NULL,
    -- Secret de l'eleve, dans son sujet chiffre : il signe sa copie et son recu.
    secret           VARCHAR(44) NOT NULL,
    preparee_le      TIMESTAMPTZ NOT NULL,
    cree_le          TIMESTAMPTZ,
    cree_par         VARCHAR(100),
    modifie_le       TIMESTAMPTZ,
    modifie_par      VARCHAR(100),
    version          INTEGER,
    CONSTRAINT uk_exa_preparation UNIQUE (examen_id, eleve_id)
);
