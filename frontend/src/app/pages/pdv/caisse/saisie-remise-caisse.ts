import { Injectable, OnDestroy, inject, signal } from '@angular/core';
import { LecteurDouchette } from '../../../shared/code-barres';
import { AvisCaisse } from './avis-caisse';
import { LignePanier } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';
import { RemiseSaisie } from './remise-ligne';
import { SaisieCaisse } from './saisie-caisse';

/** Champ de remise ouvert sous une ligne du panier ; un article scanne pendant la saisie n'y tombe pas. */
@Injectable()
export class SaisieRemiseCaisse implements OnDestroy {
  private readonly panier = inject(PanierCaisse);
  private readonly saisie = inject(SaisieCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Ligne dont la remise est en cours de saisie. */
  readonly ouverte = signal<string | null>(null);
  /** Remise telle qu'elle etait avant la rafale de touches en cours, pour la retablir si c'etait une lecture. */
  private avantRafale: { cle: string; remise?: RemiseSaisie } | null = null;
  private derniereTouche = 0;
  /** Article scanne alors que le curseur est reste dans la remise : le code va a la recherche, pas dans le montant. */
  private readonly douchette = new LecteurDouchette((code, parEntree) => {
    const avant = this.avantRafale;
    this.panier.lignes.update((lignes) =>
      lignes.map((l) => (this.panier.cleLigne(l) === avant?.cle ? { ...l, remise: avant.remise } : l)));
    this.ouverte.set(null);
    this.saisie.lire(code, parEntree);
  }, 8, true);

  basculer(l: LignePanier): void {
    this.ouverte.update((ouverte) => (ouverte === this.panier.cleLigne(l) ? null : this.panier.cleLigne(l)));
    // Le champ s'ouvre sous la ligne, parfois hors de vue en bas du panier.
    setTimeout(() => {
      const champ = document.querySelector<HTMLInputElement>('.saisie-remise input');
      champ?.scrollIntoView({ block: 'nearest' });
      champ?.focus();
    });
  }

  touche(e: KeyboardEvent, l: LignePanier): void {
    const maintenant = Date.now();
    if (maintenant - this.derniereTouche > 100) {
      this.avantRafale = { cle: this.panier.cleLigne(l), remise: l.remise };
    }
    this.derniereTouche = maintenant;
    this.douchette.touche(e);
    if (e.key === 'Enter' && !e.defaultPrevented) {
      this.ouverte.set(null);
      this.avis.focusDemande.next();
    }
  }

  ngOnDestroy(): void {
    this.douchette.arreter();
  }
}
