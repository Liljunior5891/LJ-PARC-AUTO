import { CodeFete } from '../../core/services/etat-plateforme.service';

/** Habillage d'une fete : fichiers de public/fetes (voir SOURCES.txt) et 4 couleurs de guirlande. */
export interface Decor {
  motifs: string[];
  /** Motif qui tombe sur les pages d'entree. */
  chute: string;
  couleurs: [string, string, string, string];
}

export const DECORS: Record<CodeFete, Decor> = {
  NOEL: { motifs: ['christmas-tree', 'wrapped-gift', 'santa-claus', 'bell'], chute: 'snowflake',
    couleurs: ['#e5383b', '#f6c453', '#2a9d5c', '#4d8bf0'] },
  NOUVEL_AN: { motifs: ['fireworks', 'clinking-glasses', 'party-popper', 'sparkles'], chute: 'sparkles',
    couleurs: ['#f6c453', '#b9c2cc', '#f6c453', '#5271ff'] },
  JOURNEE_FEMME: { motifs: ['hibiscus', 'bouquet', 'butterfly', 'tulip'], chute: 'blossom',
    couleurs: ['#a855c7', '#f28ab8', '#a855c7', '#f6c453'] },
  PAQUES: { motifs: ['hatching-chick', 'egg', 'rabbit-face', 'tulip'], chute: 'blossom',
    couleurs: ['#f9c74f', '#f28ab8', '#7bc96f', '#6bb7f0'] },
  FETE_NATIONALE: { motifs: ['drapeau-togo', 'balloon', 'dove', 'party-popper'], chute: 'star',
    couleurs: ['#006a4e', '#ffce00', '#d21034', '#ffce00'] },
  FETE_TRAVAIL: { motifs: ['construction-worker', 'hammer-and-wrench', 'bouquet'], chute: 'blossom',
    couleurs: ['#e5383b', '#f6c453', '#e5383b', '#2a9d5c'] },
  RAMADAN: { motifs: ['crescent-moon', 'mosque', 'prayer-beads', 'star'], chute: 'star',
    couleurs: ['#f6c453', '#1f9d78', '#f6c453', '#3a6ea5'] },
  AID_FITR: { motifs: ['mosque', 'crescent-moon', 'wrapped-gift', 'star'], chute: 'star',
    couleurs: ['#1f9d78', '#f6c453', '#1f9d78', '#f6c453'] },
  TABASKI: { motifs: ['ram', 'mosque', 'crescent-moon', 'star'], chute: 'star',
    couleurs: ['#1f9d78', '#f6c453', '#c98a4b', '#f6c453'] }
};
