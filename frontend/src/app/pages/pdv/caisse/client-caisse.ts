import { Injectable, OnDestroy, computed, inject, signal } from '@angular/core';
import { ClientPdv } from '../../../core/models/materiaux';
import { MateriauxService } from '../../../core/services/materiaux.service';

/** Le client de la vente : un simple nom, ou sa fiche retrouvee par la recherche. */
@Injectable()
export class ClientCaisse implements OnDestroy {
  private readonly service = inject(MateriauxService);

  nom = '';
  /** Fiche du client ; absente pour un client de comptoir. */
  readonly fiche = signal<ClientPdv | null>(null);
  readonly recherche = signal('');
  readonly trouves = signal<ClientPdv[]>([]);
  /** Argent depose par le client choisi, et pas encore utilise. */
  readonly soldeDepot = computed(() => this.fiche()?.soldeDepot ?? 0);
  private minuterie?: ReturnType<typeof setTimeout>;

  chercher(valeur: string): void {
    this.recherche.set(valeur);
    clearTimeout(this.minuterie);
    if (valeur.trim().length < 2) {
      this.trouves.set([]);
      return;
    }
    this.minuterie = setTimeout(() => {
      this.service.chercherClients(valeur.trim()).subscribe({
        next: (liste) => this.trouves.set(liste),
        error: () => this.trouves.set([])
      });
    }, 250);
  }

  choisir(client: ClientPdv): void {
    this.fiche.set(client);
    this.nom = client.nom;
    this.recherche.set('');
    this.trouves.set([]);
  }

  /** Client d'un devis : son nom tout de suite, sa fiche des qu'elle est lue. */
  reprendre(nom: string, id?: number | null): void {
    this.nom = nom;
    this.fiche.set(null);
    if (id) {
      this.service.client(id).subscribe({ next: (c) => this.fiche.set(c) });
    }
  }

  oublier(): void {
    this.fiche.set(null);
    this.nom = '';
  }

  /** Apres un versement, la situation du client choisi se met a jour. */
  rafraichir(): void {
    const c = this.fiche();
    if (c) {
      this.service.client(c.id).subscribe({ next: (maj) => this.fiche.set(maj) });
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.minuterie);
  }
}
