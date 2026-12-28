import { Injectable, computed, inject, signal } from '@angular/core';
import { ArticlePdv } from '../../../core/models/pdv';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { arrondi } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';

/** Ce que le stock permet de vendre et d'emporter, et ce que le caissier doit confirmer. */
@Injectable()
export class StockCaisse {
  private readonly panier = inject(PanierCaisse);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly enLigne = inject(CommandesEnLigneCaisse);

  /** Le caissier a confirme une vente qui entame le stock reserve ou depasse le stock (commerce general). */
  readonly confirme = signal(false);

  /** Livraison en plusieurs fois proposee a l'encaissement, si l'administrateur l'a activee. */
  readonly livraisonPossible = computed(() =>
    this.reglages.materiaux && !!this.reglages.valeurs()?.livraisonDifferee && !this.enLigne.chargee()
      && this.panier.lignes().some((l) => l.article.suiviStock));
  /** Reglage de l'administrateur : on peut vendre au-dela du disponible, le surplus etant livre a l'arrivage. */
  readonly surArrivagePermis = computed(() => this.livraisonPossible() && !!this.reglages.valeurs()?.venteSurArrivage);
  /** Le panier depasse le disponible d'un produit : le client ne peut pas tout emporter. */
  readonly surVente = computed(() =>
    this.panier.lignes().some((l) => l.article.suiviStock && this.panier.unitesPrises(l.article.id) > this.limiteEmporte(l.article)));

  /** Stock physique : le disponible plus ce qui est reserve pour d'autres clients. */
  physique(article: ArticlePdv): number {
    return arrondi(article.stockDisponible + (article.stockReserve ?? 0));
  }

  /**
   * Ce que le client peut emporter tout de suite : au commerce general, tout le stock
   * physique (le reserve d'autres clients peut etre entame, apres confirmation) ; sinon le disponible.
   */
  limiteEmporte(article: ArticlePdv): number {
    return this.reglages.materiaux ? Math.max(0, this.physique(article)) : article.stockDisponible;
  }

  /**
   * Commerce general : on peut depasser le disponible (le caissier confirmera a l'encaissement),
   * dans la limite du stock physique, ou au-dela si le reste peut etre livre plus tard.
   */
  depassementPermis(article: ArticlePdv, besoin: number): boolean {
    if (this.surArrivagePermis()) {
      return true;
    }
    return this.reglages.materiaux && (besoin <= this.physique(article) || !!this.reglages.valeurs()?.livraisonDifferee);
  }

  /** Previent des qu'un produit depasse son disponible ; la vente se confirme a l'encaissement. */
  avertissement(article: ArticlePdv, besoin: number): string {
    const physique = Math.max(0, this.physique(article));
    return besoin > physique
      ? `Attention : ${article.nom} n'a que ${physique} en stock. Le reste sera livre au client a l'arrivage (confirmation a l'encaissement).`
      : `Attention : vous touchez au stock reserve de ${article.nom} (${article.stockReserve ?? 0} reserve(s) pour d'autres clients). Confirmation a l'encaissement.`;
  }

  /** Ce que le caissier doit confirmer avant d'encaisser : stock reserve entame, stock manquant. */
  alertes(): string[] {
    if (!this.reglages.materiaux) {
      return [];
    }
    const vus = new Set<number>();
    const alertes: string[] = [];
    for (const l of this.panier.lignes()) {
      const a = l.article;
      if (!a.suiviStock || vus.has(a.id)) {
        continue;
      }
      vus.add(a.id);
      const pris = this.panier.unitesPrises(a.id);
      const dispo = a.stockDisponible;
      const reserve = a.stockReserve ?? 0;
      const physique = Math.max(0, this.physique(a));
      const u = a.unite ? ` ${a.unite}` : '';
      if (pris > physique) {
        alertes.push(`${a.nom} : ${physique === 0 ? 'stock a 0' : physique + u + ' en stock'}`
          + `${reserve > 0 ? ' (dont ' + reserve + ' reserve(s) pour d\'autres clients)' : ''}`
          + ` ; ${arrondi(pris - physique)}${u} manquant(s), a livrer au client a l'arrivage.`);
      } else if (pris > dispo) {
        alertes.push(`${a.nom} : vous prenez ${arrondi(pris - Math.max(0, dispo))}${u} sur les ${reserve}${u}`
          + ' reserve(s) pour d\'autres clients ; ils seront servis au prochain arrivage.');
      }
    }
    return alertes;
  }
}
