import { CodeModule, Role } from '../../../core/models/models';

/** Capture d'ecran du guide, servie depuis public/aide. */
export interface Illustration {
  src: string;
  legende: string;
}

/** Une tache ou une notion, expliquee pas a pas. */
export interface Rubrique {
  titre: string;
  texte?: string;
  etapes?: string[];
  image?: Illustration;
  /** Bon a savoir : regles, pieges, raccourcis. */
  conseils?: string[];
  /** Variantes du module ou la rubrique s'applique (toutes si absent). */
  variantes?: string[];
}

/** Chapitre du guide : il ne s'affiche que pour les profils cites. */
export interface Chapitre {
  id: string;
  titre: string;
  resume: string;
  profils: Role[];
  rubriques: Rubrique[];
  /** Variantes du module ou le chapitre s'applique, par exemple RESTAURATION (toutes si absent). */
  variantes?: string[];
  /** Affiche seulement si l'entreprise a l'un de ces modules. */
  avecUnDesModules?: CodeModule[];
  /** Affiche seulement si l'entreprise n'a aucun de ces modules. */
  sansModules?: CodeModule[];
}

export interface GuideModule {
  module: CodeModule;
  titre: string;
  intro: string;
  chapitres: Chapitre[];
}
