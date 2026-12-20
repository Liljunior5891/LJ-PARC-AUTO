-- Minutes d'attente au-dela desquelles une table s'affiche en alerte sur le plan ; 0 : jamais.
ALTER TABLE pdv_reglage_restauration ADD COLUMN delai_alerte_minutes INTEGER NOT NULL DEFAULT 20;
