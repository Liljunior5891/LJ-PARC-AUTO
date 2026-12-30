import { formatNumber } from '@angular/common';

/**
 * Montant affiche en grand corps. Le format francais separe les milliers par
 * une espace fine insecable (U+202F) qui se perd a cette taille ; l'espace
 * insecable ordinaire (U+00A0) se laisse elargir par word-spacing.
 */
export function grosMontant(valeur: number, locale: string): string {
  return formatNumber(valeur, locale, '1.0-0').replace(/ /g, ' ');
}

/**
 * Montant au franc le plus proche : le franc CFA n'a pas de centimes. Meme regle que le serveur
 * (Arrondis.francs) ; le premier arrondi efface le bruit des calculs (14,499999999 pour 14,5).
 */
export const francs = (n: number) => Math.round(Math.round(n * 1e6) / 1e6);

/** Quantite a trois decimales, comme en base. */
export const quantiteAuMillieme = (n: number) => Math.round(n * 1000) / 1000;

/**
 * Montant de chaque part d'une meme ligne (une par lieu) : la difference entre deux cumuls
 * arrondis, pour que leur somme redonne exactement le prix du tout.
 */
export function montantsDesParts(prix: number, quantites: number[]): number[] {
  let placee = 0;
  return quantites.map((q) => {
    const avant = francs(prix * placee);
    placee = quantiteAuMillieme(placee + q);
    return francs(prix * placee) - avant;
  });
}
