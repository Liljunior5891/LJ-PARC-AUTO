-- Devis enregistre en dernier par un gerant ou l'administrateur : ses remises sont accordees,
-- un caissier peut l'encaisser au-dela de son plafond.
ALTER TABLE pdv_devis ADD COLUMN remise_approuvee BOOLEAN NOT NULL DEFAULT FALSE;
