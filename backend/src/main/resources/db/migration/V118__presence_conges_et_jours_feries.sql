-- Gestion de presence, phase 2 : conges et permissions, jours feries, photo de l'employe.
-- Ils ne modifient aucun pointage : les retards et les absences sont recalcules a la lecture.

-- Absence autorisee d'un employe, en jours entiers (bornes comprises).
CREATE TABLE pres_conge (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    employe_id     BIGINT NOT NULL REFERENCES pres_employe (id) ON DELETE CASCADE,
    type           VARCHAR(20) NOT NULL,
    du             DATE NOT NULL,
    au             DATE NOT NULL,
    motif          VARCHAR(255),
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT ck_pres_conge_type CHECK (type IN ('CONGE', 'PERMISSION', 'MALADIE', 'AUTRE')),
    CONSTRAINT ck_pres_conge_dates CHECK (au >= du)
);
CREATE INDEX idx_pres_conge_periode ON pres_conge (entreprise_id, du, au);
CREATE INDEX idx_pres_conge_employe ON pres_conge (employe_id);

-- Jour ou toute l'entreprise est fermee.
CREATE TABLE pres_jour_ferie (
    id             BIGSERIAL PRIMARY KEY,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    jour           DATE NOT NULL,
    libelle        VARCHAR(80) NOT NULL,
    cree_le        TIMESTAMPTZ,
    cree_par       VARCHAR(100),
    modifie_le     TIMESTAMPTZ,
    modifie_par    VARCHAR(100),
    version        INTEGER,
    CONSTRAINT uk_pres_jour_ferie UNIQUE (entreprise_id, jour)
);

-- A part de pres_employe : les listes d'employes ne chargent pas les images.
CREATE TABLE pres_employe_photo (
    employe_id     BIGINT PRIMARY KEY REFERENCES pres_employe (id) ON DELETE CASCADE,
    entreprise_id  BIGINT NOT NULL REFERENCES entreprise (id),
    -- PNG re-encode, base64.
    photo          TEXT NOT NULL
);
