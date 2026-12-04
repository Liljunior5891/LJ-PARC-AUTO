-- Ouverture et fermeture des caisses : billettage (par defaut, comme avant) ou simple montant total.
ALTER TABLE agc_reglage ADD COLUMN comptage_par_billettage BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE pdv_reglage ADD COLUMN comptage_par_billettage BOOLEAN NOT NULL DEFAULT TRUE;
