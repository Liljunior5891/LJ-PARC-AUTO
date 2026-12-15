-- Kit de salle : Nova installe sur un mini-PC en salle, sans internet pendant l'examen.
-- Sur le kit : examen, questions et eleves importes depuis le serveur gardent leur identifiant d'origine,
-- les copies notent quand elles ont ete renvoyees au serveur.
ALTER TABLE exa_examen ADD COLUMN origine_id BIGINT;
ALTER TABLE exa_examen ADD COLUMN origine_url VARCHAR(255);
ALTER TABLE exa_examen ADD COLUMN jeton_salle VARCHAR(64);
ALTER TABLE exa_examen ADD COLUMN salle_importe_le TIMESTAMP WITH TIME ZONE;
ALTER TABLE exa_examen ADD COLUMN salle_envoi_le TIMESTAMP WITH TIME ZONE;
ALTER TABLE exa_examen ADD COLUMN salle_envoi_message VARCHAR(255);
ALTER TABLE exa_question ADD COLUMN origine_id BIGINT;
ALTER TABLE exa_eleve ADD COLUMN origine_id BIGINT;
ALTER TABLE exa_copie ADD COLUMN salle_envoyee_le TIMESTAMP WITH TIME ZONE;
ALTER TABLE exa_copie ADD COLUMN salle_message VARCHAR(255);
-- Sur le serveur : copie recue d'un kit de salle (elle sera mise a jour par les envois suivants du kit).
ALTER TABLE exa_copie ADD COLUMN depuis_salle BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX ux_exa_examen_origine ON exa_examen (entreprise_id, origine_id) WHERE origine_id IS NOT NULL;
