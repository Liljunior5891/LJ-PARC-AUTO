import { francs } from '../../../shared/montant';

/** Remise saisie sur une ligne du panier : en francs sur toute la ligne, ou en pourcentage. */
export interface RemiseSaisie {
  valeur: number;
  pourcent: boolean;
}

const centimes = (n: number) => Math.round(n * 100) / 100;

/** Remise impossible : plus que le montant de la ligne, ou plus de 100 %. Elle n'est pas appliquee. */
export function remiseExcessive(montant: number, remise?: RemiseSaisie): boolean {
  return !!remise && remise.valeur > (remise.pourcent ? 100 : centimes(montant));
}

/** Remise en francs ; un pourcentage est arrondi au franc inferieur (jamais au-dela du plafond). */
export function montantRemise(montant: number, remise?: RemiseSaisie): number {
  const valeur = Math.max(0, remise?.valeur || 0);
  if (remiseExcessive(montant, remise)) {
    return 0;
  }
  return remise?.pourcent ? Math.floor(centimes((montant * valeur) / 100)) : francs(valeur);
}

/**
 * Remise d'une ligne partagee entre ses parts (une par lieu), au prorata et au franc ;
 * le reste va aux parts qui peuvent encore le porter : aucune ne depasse son montant.
 */
export function repartirRemise(remise: number, montants: number[]): number[] {
  const bornes = montants.map(centimes);
  const total = bornes.reduce((s, m) => s + m, 0);
  const parts = bornes.map((m) => (total > 0 ? Math.min(m, Math.floor((remise * m) / total)) : 0));
  let reste = centimes(remise - parts.reduce((s, p) => s + p, 0));
  for (let i = parts.length - 1; i >= 0 && reste > 0; i--) {
    const ajout = Math.min(reste, centimes(bornes[i] - parts[i]));
    parts[i] = centimes(parts[i] + ajout);
    reste = centimes(reste - ajout);
  }
  return parts;
}

/**
 * Meme controle que le serveur, pour une vente sans connexion : la remise d'un produit
 * (toutes lignes confondues) puis celle du ticket. Renvoie ce qui depasse, ou null.
 */
export function remiseAuDelaDuPlafond(lignes: { cle: string; nom: string; montant: number; remise: number }[],
                                      remiseTicket: number, plafond: number): string | null {
  const depasse = (remise: number, montant: number) => montant > 0 && centimes((remise * 100) / montant) > plafond;
  const produits = new Map<string, { nom: string; montant: number; remise: number }>();
  for (const l of lignes) {
    const p = produits.get(l.cle) ?? { nom: l.nom, montant: 0, remise: 0 };
    produits.set(l.cle, { nom: l.nom, montant: p.montant + l.montant, remise: p.remise + l.remise });
  }
  for (const p of produits.values()) {
    if (depasse(p.remise, p.montant)) {
      return `la remise sur ${p.nom}`;
    }
  }
  const total = lignes.reduce((s, l) => s + l.montant, 0);
  return depasse(lignes.reduce((s, l) => s + l.remise, remiseTicket), total) ? 'la remise du ticket' : null;
}
