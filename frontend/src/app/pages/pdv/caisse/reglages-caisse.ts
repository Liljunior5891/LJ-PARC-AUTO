import { Injectable, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { ReglagesMateriaux } from '../../../core/models/materiaux';

const CLE_REMISES_MASQUEES = 'pdv.remises-masquees';

/** Ce que l'administrateur et ce poste ont choisi pour la caisse. */
@Injectable()
export class ReglagesCaisse {
  /** Commerce general et distribution : comptes clients, credit, devis, livraisons. */
  readonly materiaux = inject(AuthService).estMateriaux();
  /** Reglages du commerce general ; absents tant qu'ils ne sont pas lus. */
  readonly valeurs = signal<ReglagesMateriaux | null>(null);
  /** Facture et recu sans le detail des remises (prix nets), choisi a la caisse et retenu sur l'appareil. */
  readonly remisesMasquees = signal(localStorage.getItem(CLE_REMISES_MASQUEES) === '1');

  masquerRemises(masquer: boolean): void {
    this.remisesMasquees.set(masquer);
    localStorage.setItem(CLE_REMISES_MASQUEES, masquer ? '1' : '0');
  }
}
