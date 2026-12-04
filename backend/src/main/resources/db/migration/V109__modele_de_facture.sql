-- Modele de facture choisi par l'entreprise pour ses documents remis aux clients
-- (factures, devis, bons, contrats) : CLASSIQUE (par defaut) ou MODERNE.
ALTER TABLE parametre_societe ADD COLUMN modele_facture VARCHAR(20) NOT NULL DEFAULT 'CLASSIQUE';
ALTER TABLE parametre_societe ADD CONSTRAINT ck_parametre_societe_modele_facture
    CHECK (modele_facture IN ('CLASSIQUE', 'MODERNE'));
