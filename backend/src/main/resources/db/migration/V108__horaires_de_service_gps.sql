-- Horaires de service propres a chaque entreprise pour l'alerte « Utilisation hors horaires » du GPS.
-- Debut egal a fin : alerte desactivee. Debut apres fin : service de nuit (ex. 18 h -> 6 h).
ALTER TABLE parc_reglage
    ADD COLUMN gps_heure_debut_service INTEGER NOT NULL DEFAULT 5,
    ADD COLUMN gps_heure_fin_service   INTEGER NOT NULL DEFAULT 21,
    ADD CONSTRAINT ck_parc_reglage_heures_gps CHECK (
        gps_heure_debut_service BETWEEN 0 AND 23 AND gps_heure_fin_service BETWEEN 0 AND 23);
