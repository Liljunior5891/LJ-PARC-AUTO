import { Injectable, inject, signal } from '@angular/core';
import { CategorieDepense, Depense, LigneCategorieDepense, LigneChargeGenerale, StatutDepenseParc } from '../../core/models/finance';
import { Page } from '../../core/models/models';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { DepenseService } from '../../core/services/depense.service';
import { datesDePeriode } from '../../shared/periodes';
import { SuiteDePages, cumulerPage } from '../../shared/suite-liste';
import { MessagesDepenses } from './messages-depenses';

/** Les depenses de la periode, filtrees, et la repartition qui les accompagne. */
@Injectable()
export class ListeDepenses {
  private readonly service = inject(DepenseService);
  private readonly charges = inject(ChargesParcService);
  private readonly messages = inject(MessagesDepenses);

  readonly page = signal<Page<Depense> | null>(null);
  readonly repartition = signal<LigneCategorieDepense[]>([]);
  readonly repartitionCharges = signal<LigneChargeGenerale[]>([]);
  readonly chargement = signal(false);

  /** Repartition de la periode precedente de meme duree, pour l'evolution. */
  readonly repartitionPrecedente = signal<LigneCategorieDepense[] | null>(null);

  // Filtres
  recherche = '';

  type: '' | 'VEHICULE' | 'GENERALE' = '';
  categorie: CategorieDepense | '' = '';
  statut: StatutDepenseParc | '' = '';
  camionId?: number;
  debut = datesDePeriode('CE_MOIS').du;
  fin = datesDePeriode('AUJOURDHUI').du;
  private readonly suite = new SuiteDePages();

  charger(): void {
    this.chargement.set(true);
    this.service
      .lister({
        q: this.recherche, categorie: this.categorie, camionId: this.type === 'GENERALE' ? undefined : this.camionId,
        debut: this.debut, fin: this.fin, type: this.type, statut: this.statut, page: this.suite.numero()
      })
      .subscribe({
        next: (page) => {
          this.page.set(cumulerPage(this.page(), page));
          this.chargement.set(false);
          this.messages.erreur.set(null);
        },
        error: () => {
          this.chargement.set(false);
          this.messages.erreur.set('Chargement des depenses impossible.');
        }
      });
    this.service.repartition(this.debut, this.fin, this.camionId).subscribe({ next: (lignes) => this.repartition.set(lignes) });
    this.chargerPeriodePrecedente();
    this.charges.repartitionCharges(this.debut, this.fin).subscribe({ next: (l) => this.repartitionCharges.set(l) });
  }

  /** Meme nombre de jours, juste avant le debut de la periode choisie. */
  private chargerPeriodePrecedente(): void {
    const d = new Date(this.debut + 'T12:00:00');
    const f = new Date(this.fin + 'T12:00:00');
    if (!this.debut || !this.fin || Number.isNaN(d.getTime()) || Number.isNaN(f.getTime()) || f < d) {
      this.repartitionPrecedente.set(null);
      return;
    }
    const jours = Math.round((f.getTime() - d.getTime()) / 86400000) + 1;
    const finAvant = new Date(d);
    finAvant.setDate(finAvant.getDate() - 1);
    const debutAvant = new Date(finAvant);
    debutAvant.setDate(debutAvant.getDate() - (jours - 1));
    const iso = (x: Date) => `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`;
    this.service.repartition(iso(debutAvant), iso(finAvant), this.camionId).subscribe({
      next: (l) => this.repartitionPrecedente.set(l),
      error: () => this.repartitionPrecedente.set(null)
    });
  }

  filtrer(): void {
    this.page.set(null);
    this.charger();
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  changerPage(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }
}
