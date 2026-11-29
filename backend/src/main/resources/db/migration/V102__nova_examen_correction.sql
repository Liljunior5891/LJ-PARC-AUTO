-- Nova Examen, phase 2 : entree en salle par code QR, photos de la camera,
-- correction a la main (simple ou double, anonyme) et publication des notes.

-- ------------------------------------------------------------------ reglages de l'examen
ALTER TABLE exa_examen
    -- En salle : l'eleve ne commence qu'avec le code qui change, affiche par le surveillant.
    ADD COLUMN entree_qr          BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN secret_qr          VARCHAR(40),
    -- Les correcteurs ne voient qu'un numero de copie jusqu'a la publication des notes.
    ADD COLUMN anonymat           BOOLEAN NOT NULL DEFAULT FALSE,
    -- Deux correcteurs differents ; au-dela de l'ecart (en points de la note), un arbitrage.
    ADD COLUMN double_correction  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ecart_arbitrage    NUMERIC(6, 2) NOT NULL DEFAULT 2,
    ADD CONSTRAINT ck_exa_examen_ecart CHECK (ecart_arbitrage >= 0);

-- ------------------------------------------------------------------ copies
ALTER TABLE exa_copie
    ADD COLUMN numero_anonyme   VARCHAR(8),
    -- A_CORRIGER, SECOND_TOUR (double correction), ARBITRAGE (ecart trop grand), CORRIGEE.
    ADD COLUMN etat_correction  VARCHAR(12),
    ADD COLUMN entree_salle_le  TIMESTAMPTZ,
    ADD CONSTRAINT ck_exa_copie_correction CHECK (etat_correction IS NULL
        OR etat_correction IN ('A_CORRIGER', 'SECOND_TOUR', 'ARBITRAGE', 'CORRIGEE'));

-- Copies deja ouvertes : leur identifiant sur 8 chiffres (sans troncature jusqu'a 99 999 999) ; les nouvelles
-- tirent 6 caracteres sans 0 ni 1, sans risque de rencontre.
UPDATE exa_copie SET numero_anonyme = lpad(id::text, 8, '0') WHERE numero_anonyme IS NULL;
UPDATE exa_copie SET etat_correction = CASE WHEN a_corriger THEN 'A_CORRIGER' ELSE 'CORRIGEE' END
WHERE statut = 'REMISE';
ALTER TABLE exa_copie ALTER COLUMN numero_anonyme SET NOT NULL;
CREATE UNIQUE INDEX uk_exa_copie_anonyme ON exa_copie (examen_id, numero_anonyme);

-- ------------------------------------------------------------------ corrections
-- Une ligne par copie et par tour : 1 et 2 pour les deux correcteurs, 3 pour l'arbitrage.
CREATE TABLE exa_correction (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    copie_id        BIGINT NOT NULL REFERENCES exa_copie (id) ON DELETE CASCADE,
    tour            INTEGER NOT NULL,
    correcteur_id   BIGINT NOT NULL REFERENCES utilisateur (id),
    -- Points et commentaire par question : {"12":{"points":1.5,"commentaire":"..."}}.
    points          TEXT NOT NULL DEFAULT '{}',
    total           NUMERIC(8, 2),
    terminee        BOOLEAN NOT NULL DEFAULT FALSE,
    terminee_le     TIMESTAMPTZ,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER,
    CONSTRAINT uk_exa_correction UNIQUE (copie_id, tour),
    CONSTRAINT ck_exa_correction_tour CHECK (tour BETWEEN 1 AND 3)
);
CREATE INDEX ix_exa_correction_correcteur ON exa_correction (correcteur_id);

-- ------------------------------------------------------------------ photos de la camera
CREATE TABLE exa_photo (
    id              BIGSERIAL PRIMARY KEY,
    entreprise_id   BIGINT NOT NULL REFERENCES entreprise (id),
    copie_id        BIGINT NOT NULL REFERENCES exa_copie (id) ON DELETE CASCADE,
    prise_le        TIMESTAMPTZ NOT NULL,
    chemin          VARCHAR(255) NOT NULL,
    cree_le         TIMESTAMPTZ,
    cree_par        VARCHAR(100),
    modifie_le      TIMESTAMPTZ,
    modifie_par     VARCHAR(100),
    version         INTEGER
);
CREATE INDEX ix_exa_photo_copie ON exa_photo (copie_id, prise_le);
