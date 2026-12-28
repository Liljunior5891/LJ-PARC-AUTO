import { Injectable, OnDestroy, inject } from '@angular/core';
import { FinDeSaisie, LecteurDouchette } from '../../../shared/code-barres';
import { AjoutCaisse } from './ajout-caisse';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse } from './catalogue-caisse';

/** Ce qui est tape ou scanne dans la recherche, jusqu'au produit a ajouter. */
@Injectable()
export class SaisieCaisse implements OnDestroy {
  private readonly catalogue = inject(CatalogueCaisse);
  private readonly ajout = inject(AjoutCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Douchette sans Entree : le code complet dans la recherche passe au panier. */
  private readonly finDeSaisie = new FinDeSaisie(() => this.ajout.ajouterSiCodeComplet());
  /** Lectures faites alors que le focus n'est pas dans la recherche. */
  private readonly douchette = new LecteurDouchette((code, parEntree) => {
    // « 3* » deja tape : la lecture le complete au lieu de l'effacer.
    const recherche = this.catalogue.recherche();
    const prefixe = /^\s*\d+(?:[.,]\d+)?\s*\*\s*$/.test(recherche) ? recherche.trim() : '';
    this.lire(prefixe + code, parEntree);
  });

  /**
   * Saisie dans la recherche. Beaucoup de douchettes n'envoient pas Entree
   * apres le code : des que la frappe s'arrete et que le champ contient
   * exactement le code-barres d'un produit, celui-ci passe au panier.
   */
  saisir(valeur: string): void {
    this.catalogue.recherche.set(valeur);
    this.finDeSaisie.relancer();
  }

  valider(): void {
    this.finDeSaisie.arreter();
    this.ajout.valider();
  }

  /** Code lu a la douchette, ou que soit le curseur. */
  lire(code: string, parEntree: boolean): void {
    this.catalogue.recherche.set(code);
    if (parEntree) {
      this.valider();
    } else if (!this.ajout.ajouterSiCodeComplet()) {
      this.avis.focusDemande.next();
    }
  }

  touche(e: KeyboardEvent, active: boolean): void {
    this.douchette.touche(e, active);
  }

  ngOnDestroy(): void {
    this.finDeSaisie.arreter();
    this.douchette.arreter();
  }
}
