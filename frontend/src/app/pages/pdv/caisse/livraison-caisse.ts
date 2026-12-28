import { Injectable, computed, inject, signal } from '@angular/core';
import { LignePanier, cle } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';
import { StockCaisse } from './stock-caisse';

/** Livraison en plusieurs fois : ce que le client emporte maintenant, le reste etant livre plus tard. */
@Injectable()
export class LivraisonCaisse {
  private readonly panier = inject(PanierCaisse);
  private readonly stock = inject(StockCaisse);

  readonly resteALivrer = signal(false);
  /** Quantite emportee, par ligne du panier. */
  private readonly emportes = signal<Record<string, number | null>>({});

  /** Chaque quantite est possible et il reste bien quelque chose a livrer. */
  readonly valide = computed(() => {
    const lignes = this.lignes();
    const valeurs = lignes.map((l) => this.emporte(l));
    return lignes.every((l, i) => valeurs[i] >= 0 && valeurs[i] <= this.maximum(l))
      && lignes.some((l, i) => valeurs[i] < l.quantite);
  });

  /** Bascule : le client emporte tout, ou seulement une partie (rien par defaut, a ajuster ligne par ligne). */
  basculer(reste: boolean): void {
    this.resteALivrer.set(reste);
    this.emportes.set(reste ? Object.fromEntries(this.lignes().map((l) => [cle(l), 0])) : {});
  }

  /** Le client n'emporte que ce qui est disponible, dans l'unite de la ligne. */
  maximum(l: LignePanier): number {
    // Sans arrondi : 233 barres d'une tonne de 270 doivent rester emportables.
    const disponible = this.stock.limiteEmporte(l.article) / (l.conditionnement?.coefficient ?? 1);
    return Math.max(0, Math.min(l.quantite, disponible));
  }

  emporte(l: LignePanier): number {
    return this.emportes()[cle(l)] ?? 0;
  }

  changer(l: LignePanier, valeur: number | null): void {
    this.emportes.update((e) => ({ ...e, [cle(l)]: valeur }));
  }

  /** Seuls les produits en stock se remettent ; un service compte comme livre. */
  private lignes(): LignePanier[] {
    return this.panier.lignes().filter((l) => l.article.suiviStock);
  }
}
