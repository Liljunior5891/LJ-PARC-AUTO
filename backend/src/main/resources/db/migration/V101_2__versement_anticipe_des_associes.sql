-- Versement des associes : a la fin du mois (par defaut, comme avant) ou a tout moment.
ALTER TABLE pdv_reglage ADD COLUMN versement_associes_anticipe BOOLEAN NOT NULL DEFAULT FALSE;
