import { Injectable, signal } from '@angular/core';

/** Ce que l'ecran dit du resultat d'une operation. */
@Injectable()
export class MessagesDepenses {
  readonly erreur = signal<string | null>(null);
  readonly erreurModale = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
}
