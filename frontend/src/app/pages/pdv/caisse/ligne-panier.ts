import { ArticlePdv } from '../../../core/models/pdv';
import { Conditionnement } from '../../../core/models/materiaux';
import { francs, quantiteAuMillieme } from '../../../shared/montant';
import { RemiseSaisie, montantRemise } from './remise-ligne';

/** Ligne du panier en cours de constitution. */
export interface LignePanier {
  article: ArticlePdv;
  /** Quincaillerie : conditionnement vendu (tonne, botte, carton) ; absent pour l'unite de base. */
  conditionnement?: Conditionnement | null;
  quantite: number;
  /** Remise sur ce seul produit, en francs sur toute la ligne ou en pourcentage. */
  remise?: RemiseSaisie;
}

/** Arrondi au millieme, pour comparer des quantites decimales. */
export const arrondi = quantiteAuMillieme;

/** Cle d'une ligne : le produit et son conditionnement. */
export const cle = (l: { article: ArticlePdv; conditionnement?: Conditionnement | null }) =>
  `${l.article.id}:${l.conditionnement?.id ?? 0}`;

/** Prix unitaire d'une ligne : celui du conditionnement, sinon celui du produit. */
export const prix = (l: LignePanier) => l.conditionnement?.prixVente ?? l.article.prixVente;

/** Montant de la ligne avant remise, au franc. */
export const montantDe = (l: LignePanier) => francs(prix(l) * l.quantite);

/** Remise de la ligne en francs ; un pourcentage suit la quantite. */
export const remiseDe = (l: LignePanier) => montantRemise(montantDe(l), l.remise);

/** Unites de base sorties du stock par une ligne. */
export const unitesDeBase = (l: LignePanier) => l.quantite * (l.conditionnement?.coefficient ?? 1);

export const libelleUnite = (l: LignePanier) => l.conditionnement?.nom ?? l.article.unite ?? 'unite';

export const uniteBase = (l: LignePanier) => l.article.unite ?? 'unite';

/**
 * Vendu en tonne, botte ou carton : ce qui est emporte se compte dans l'unite du stock
 * (233 barres d'une tonne de 270), le reste partant avec le bon.
 */
export const enBase = (l: LignePanier, quantite: number | null) => arrondi((quantite ?? 0) * (l.conditionnement?.coefficient ?? 1));

export const depuisBase = (l: LignePanier, base: number | null) => (base == null ? null : base / (l.conditionnement?.coefficient ?? 1));
