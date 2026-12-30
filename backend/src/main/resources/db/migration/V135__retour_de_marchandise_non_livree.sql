-- Retour ou echange d'un produit vendu mais pas encore remis au client : rien ne rentre
-- en stock, la reservation est seulement liberee.
ALTER TABLE pdv_ligne_retour_client ADD COLUMN non_livre BOOLEAN NOT NULL DEFAULT FALSE;
