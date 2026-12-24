-- Badges de l'ecole : photo d'un eleve ou d'un compte (prof, surveillant, secretariat...),
-- et personnel sans compte (gardien, cantine, chauffeur) saisi pour son badge.
CREATE TABLE ecl_badge (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    eleve_id        BIGINT REFERENCES exa_eleve (id) ON DELETE CASCADE,
    utilisateur_id  BIGINT REFERENCES utilisateur (id) ON DELETE CASCADE,
    -- Personnel sans compte : son etablissement, son nom et sa fonction.
    etablissement_id BIGINT REFERENCES exa_etablissement (id),
    nom             VARCHAR(150),
    fonction        VARCHAR(80),
    -- Photo carree reduite par le navigateur, en data URL.
    photo           TEXT,
    actif           BOOLEAN NOT NULL DEFAULT TRUE,
    cree_le TIMESTAMPTZ, cree_par VARCHAR(100), modifie_le TIMESTAMPTZ, modifie_par VARCHAR(100), version INTEGER,
    CONSTRAINT uk_ecl_badge_eleve UNIQUE (eleve_id),
    CONSTRAINT uk_ecl_badge_utilisateur UNIQUE (utilisateur_id),
    CONSTRAINT ck_ecl_badge_personne CHECK (num_nonnulls(eleve_id, utilisateur_id, etablissement_id) = 1
        AND (etablissement_id IS NULL OR (nom IS NOT NULL AND fonction IS NOT NULL)))
);
CREATE INDEX ix_ecl_badge_etablissement ON ecl_badge (entreprise_id, etablissement_id);
