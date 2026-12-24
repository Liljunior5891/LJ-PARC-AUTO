-- Code QR dans les chambres : le client en sejour commande au restaurant depuis sa chambre.
ALTER TABLE htl_chambre ADD COLUMN jeton_qr VARCHAR(40);
UPDATE htl_chambre SET jeton_qr = replace(gen_random_uuid()::text, '-', '');
ALTER TABLE htl_chambre ALTER COLUMN jeton_qr SET NOT NULL;
-- Unique sur toute la plateforme : le jeton seul designe la chambre.
CREATE UNIQUE INDEX uk_htl_chambre_jeton_qr ON htl_chambre (jeton_qr);

-- Sejour qui a passe la commande : le client suivant de la chambre ne la voit pas.
ALTER TABLE pdv_commande ADD COLUMN sejour_id BIGINT REFERENCES htl_reservation (id);
CREATE INDEX ix_pdv_commande_sejour ON pdv_commande (sejour_id) WHERE sejour_id IS NOT NULL;
