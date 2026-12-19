-- 188 barres pour 360 000 F : le cout unitaire 1 914,8936 etait arrondi a 1 914,89
-- et la commande retombait a 359 999 F. Six decimales partout, comme les lignes de vente (V99).
ALTER TABLE pdv_ligne_commande_fournisseur ALTER COLUMN cout_unitaire TYPE NUMERIC(20, 6);
ALTER TABLE pdv_article ALTER COLUMN prix_achat TYPE NUMERIC(20, 6);
ALTER TABLE pdv_mouvement_stock ALTER COLUMN cout_unitaire TYPE NUMERIC(20, 6);
ALTER TABLE pdv_lot_stock ALTER COLUMN cout_unitaire TYPE NUMERIC(20, 6);
ALTER TABLE pdv_sortie_lot ALTER COLUMN cout_unitaire TYPE NUMERIC(20, 6);

-- Total saisi pour la ligne : il fait foi (30 000 vis pour 100 000 F ne tombent juste avec aucun
-- cout unitaire). Nul quand c'est le cout qui a ete saisi.
ALTER TABLE pdv_ligne_commande_fournisseur ADD COLUMN total_saisi NUMERIC(16, 2);
