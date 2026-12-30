import { Injectable, computed, signal } from '@angular/core';
import { francs } from '../../../shared/montant';
import { LignePanier, arrondi, cle, montantDe, remiseDe, unitesDeBase } from './ligne-panier';
import { remiseExcessive } from './remise-ligne';

/** Le panier du client : ses lignes, ses remises et ses totaux. */
@Injectable()
export class PanierCaisse {
  readonly lignes = signal<LignePanier[]>([]);
  /** Remise sur le ticket, en francs. */
  readonly remise = signal(0);
  /** Le panier a change depuis le chargement d'un devis : il faut l'enregistrer avant de l'encaisser. */
  readonly modifie = signal(false);

  /** Ligne du panier a l'unite de base, par produit : la carte du produit affiche alors son compteur. */
  readonly parProduit = computed(
    () => new Map(this.lignes().filter((l) => !l.conditionnement).map((l) => [l.article.id, l]))
  );
  readonly totalBrut = computed(() => this.lignes().reduce((somme, l) => somme + montantDe(l) - remiseDe(l), 0));
  readonly total = computed(() => Math.max(0, this.totalBrut() - francs(this.remise() || 0)));
  readonly nombreArticles = computed(() => this.lignes().reduce((somme, l) => somme + l.quantite, 0));

  /** Ajoute la ligne, ou sa quantite a la ligne du meme produit dans la meme unite. */
  ajouter(nouvelle: LignePanier): void {
    this.lignes.update((lignes) => {
      const existante = lignes.find((l) => cle(l) === cle(nouvelle));
      return existante
        ? lignes.map((l) => (l === existante ? { ...l, quantite: arrondi(l.quantite + nouvelle.quantite) } : l))
        : [...lignes, { ...nouvelle, quantite: arrondi(nouvelle.quantite) }];
    });
    this.modifie.set(true);
  }

  fixerQuantite(ligne: LignePanier, quantite: number): void {
    this.lignes.update((lignes) => lignes.map((l) => (cle(l) === cle(ligne) ? { ...l, quantite } : l)));
    this.modifie.set(true);
  }

  retirer(ligne: LignePanier): void {
    this.lignes.update((lignes) => lignes.filter((l) => cle(l) !== cle(ligne)));
    this.modifie.set(true);
  }

  vider(): void {
    this.lignes.set([]);
    this.remise.set(0);
    this.modifie.set(false);
  }

  /** Unites de base deja prises dans le panier pour un produit, toutes unites confondues. */
  unitesPrises(articleId: number): number {
    return this.lignes().filter((l) => l.article.id === articleId).reduce((s, l) => s + unitesDeBase(l), 0);
  }

  /**
   * Cle propre a une ligne du panier : un devis peut contenir deux fois le meme produit
   * (a deux prix), et chaque ligne a alors sa propre repartition entre les lieux.
   */
  cleLigne(l: LignePanier): string {
    const memes = this.lignes().filter((x) => cle(x) === cle(l));
    const rang = memes.indexOf(l);
    return rang > 0 ? `${cle(l)}#${rang}` : cle(l);
  }

  changerRemise(ligne: LignePanier, valeur: number | null, pourcent: boolean): void {
    const remise = valeur && valeur > 0 ? { valeur, pourcent } : { valeur: 0, pourcent };
    this.lignes.update((lignes) => lignes.map((l) => (l === ligne ? { ...l, remise } : l)));
    this.modifie.set(true);
  }

  /** Francs ou pourcentage : le nombre deja tape ne change pas de sens, il est a ressaisir. */
  changerUniteRemise(ligne: LignePanier, pourcent: boolean): void {
    if (!!ligne.remise?.pourcent !== pourcent) {
      this.changerRemise(ligne, null, pourcent);
    }
  }

  remiseRefusee(l: LignePanier): boolean {
    return remiseExcessive(montantDe(l), l.remise);
  }
}
