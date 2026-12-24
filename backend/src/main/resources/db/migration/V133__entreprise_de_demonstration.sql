-- Entreprise de demonstration : ses messages et paiements sont simules, et le script
-- scripts/demo ne touche que l'entreprise ainsi marquee. Une seule par installation.
ALTER TABLE entreprise ADD COLUMN demo BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX uq_entreprise_demo ON entreprise (demo) WHERE demo;
