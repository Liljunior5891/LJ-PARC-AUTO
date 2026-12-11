-- Paiement des commandes de la Marketplace par PayGate (Flooz, T-Money) : reseau et numero
-- du telephone qui recoit la demande de paiement.
alter table mkt_commande add column reseau_paiement varchar(10);
alter table mkt_commande add column telephone_paiement varchar(20);
create index ix_mkt_commande_reference_paiement on mkt_commande (reference_paiement);
