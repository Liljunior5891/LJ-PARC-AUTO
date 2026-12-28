import { Injectable, signal } from '@angular/core';
import { Subject } from 'rxjs';

/** Messages de la caisse au caissier ; apres chacun, la recherche reprend le curseur. */
@Injectable()
export class AvisCaisse {
  readonly erreur = signal<string | null>(null);
  readonly information = signal<string | null>(null);
  /** L'ecran remet le curseur dans la recherche, pour la douchette. */
  readonly focusDemande = new Subject<void>();

  signaler(message: string): void {
    this.information.set(message);
    this.focusDemande.next();
  }

  /** Message du serveur, sinon celui propose. */
  message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
