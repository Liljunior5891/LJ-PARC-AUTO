-- Caisse « Commerce general » : vente confirmee sur le stock reserve ou au-dela du stock,
-- remises masquees sur la facture et le recu, mention de non-reprise des marchandises.
ALTER TABLE pdv_vente ADD COLUMN remises_masquees BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pdv_vente ADD COLUMN stock_force VARCHAR(500);
ALTER TABLE pdv_reglage_materiaux ADD COLUMN mention_non_retour VARCHAR(300)
    DEFAULT 'Les marchandises vendues ne sont ni reprises ni échangées.';
CREATE INDEX ix_pdv_vente_stock_force ON pdv_vente (date_vente) WHERE stock_force IS NOT NULL;
