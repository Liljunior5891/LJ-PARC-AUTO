import { Injectable, computed, inject, signal } from '@angular/core';
import { DetailCompte, ResumeCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';

/** Les comptes et celui qui est ouvert, relus apres chaque operation, et ce que l'ecran dit du resultat. */
@Injectable()
export class SuiviComptes {
  private readonly service = inject(ComptesSpeciauxService);

  readonly comptes = signal<ResumeCompte[]>([]);
  readonly detail = signal<DetailCompte | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly envoi = signal(false);
  readonly erreurSaisie = signal<string | null>(null);

  readonly totaux = computed(() => this.comptes().reduce((t, c) => ({
    solde: t.solde + c.situation.solde,
    stock: t.stock + c.situation.valeurStock,
    capital: t.capital + c.situation.capital
  }), { solde: 0, stock: 0, capital: 0 }));

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.lister().subscribe({
      next: (c) => {
        this.comptes.set(c);
        this.chargement.set(false);
        const ouvert = this.detail();
        if (ouvert) {
          this.ouvrir(ouvert.compte.id);
        }
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement des comptes impossible.');
      }
    });
  }

  ouvrir(id: number): void {
    this.service.detail(id).subscribe({
      next: (d) => this.detail.set(d),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du compte impossible.')
    });
  }

  fermerDetail(): void {
    this.detail.set(null);
  }

  echec(e: { error?: { message?: string } }): void {
    this.envoi.set(false);
    this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement impossible.');
  }
}
