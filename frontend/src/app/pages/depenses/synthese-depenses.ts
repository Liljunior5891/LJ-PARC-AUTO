import { Injectable, computed, inject, signal } from '@angular/core';
import { LigneCategorieDepense } from '../../core/models/finance';
import { Camion } from '../../core/models/models';
import { ListeDepenses } from './liste-depenses';

/** Les chiffres de la periode : totaux, evolution et parts. */
@Injectable()
export class SyntheseDepenses {
  private readonly liste = inject(ListeDepenses);

  readonly camions = signal<Camion[]>([]);
  readonly totalPeriode = computed(() => this.liste.repartition().reduce((cumul, ligne) => cumul + ligne.total, 0));
  readonly totalPrecedent = computed(() => (this.liste.repartitionPrecedente() ?? []).reduce((t, l) => t + l.total, 0));

  /** Evolution en % par rapport a la periode precedente ; null sans base de comparaison. */
  readonly evolution = computed(() => {
    const avant = this.totalPrecedent();
    return this.liste.repartitionPrecedente() && avant > 0 ? Math.round(((this.totalPeriode() - avant) * 100) / avant) : null;
  });

  readonly nombreOperations = computed(() => this.liste.repartition().reduce((t, l) => t + l.nombre, 0));
  readonly totalCharges = computed(() => this.liste.repartition().filter((l) => l.categorie === 'CHARGE_GENERALE').reduce((t, l) => t + l.total, 0));
  readonly totalVehicules = computed(() => this.totalPeriode() - this.totalCharges());
  readonly operationsVehicules = computed(() => this.liste.repartition().filter((l) => l.categorie !== 'CHARGE_GENERALE').reduce((t, l) => t + l.nombre, 0));

  /** Cout moyen par vehicule actif (tout le parc seulement). */
  readonly coutParVehicule = computed(() => (this.camions().length ? Math.round(this.totalVehicules() / this.camions().length) : 0));

  /** Part d'un montant dans le total de la periode, en pourcentage entier. */
  pourcent(montant: number): number {
    const total = this.totalPeriode();
    return total === 0 ? 0 : Math.round((montant / total) * 100);
  }

  part(ligne: LigneCategorieDepense): number {
    const total = this.totalPeriode();
    return total === 0 ? 0 : Math.round((ligne.total / total) * 100);
  }
}
