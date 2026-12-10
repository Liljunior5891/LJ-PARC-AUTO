-- =============================================================================
-- V112 : Nova Examen, logo de l'etablissement et coefficients par classe.
--
-- Le logo (PNG re-encode, en base64) s'affiche dans l'espace eleve et sur les
-- bulletins. Le coefficient d'une matiere reste celui de l'etablissement, sauf
-- si une classe le remplace (ex. Maths coef 5 en serie C, coef 2 en serie A).
-- =============================================================================

ALTER TABLE exa_etablissement
    ADD COLUMN logo_base64 TEXT;

CREATE TABLE exa_coefficient_classe (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    classe_id      BIGINT NOT NULL REFERENCES exa_classe (id) ON DELETE CASCADE,
    matiere_id     BIGINT NOT NULL REFERENCES exa_matiere (id) ON DELETE CASCADE,
    coefficient    NUMERIC(5, 2) NOT NULL,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_exa_coefficient_classe UNIQUE (classe_id, matiere_id),
    CONSTRAINT ck_exa_coefficient_classe CHECK (coefficient > 0)
);
