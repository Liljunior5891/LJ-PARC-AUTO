import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AvancePaie, EmployePaie, libelleMois } from '../../../core/models/paie';
import { PaieService } from '../../../core/services/paie.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';

function mois(decalage = 0): string {
  const d = new Date();
  d.setMonth(d.getMonth() + decalage, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/** Avances sur salaire : chacune est retenue sur le bulletin du mois choisi. */
@Component({
  selector: 'app-avances-paie',
  imports: [FormsModule, DecimalPipe, DatePipe, Modale, ChampMontant],
  templateUrl: './avances-paie.html',
  styleUrl: '../employes/employes-paie.scss'
})
export class AvancesPaie implements OnInit {
  private readonly service = inject(PaieService);

  readonly libelleMois = libelleMois;
  readonly avances = signal<AvancePaie[]>([]);
  readonly employes = signal<EmployePaie[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly formulaireOuvert = signal(false);
  formulaire = this.vide();

  ngOnInit(): void {
    this.charger();
    this.service.employes().subscribe({ next: (e) => this.employes.set(e.filter((x) => x.actif)) });
  }

  private charger(): void {
    this.service.avances().subscribe({
      next: (a) => this.avances.set(a),
      error: () => this.erreur.set('Chargement des avances impossible.')
    });
  }

  nouvelle(): void {
    this.formulaire = this.vide();
    this.erreurFormulaire.set(null);
    this.formulaireOuvert.set(true);
  }

  enregistrer(): void {
    if (!this.formulaire.employeId || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.service.creerAvance({ ...this.formulaire, employeId: this.formulaire.employeId }).subscribe({
      next: () => {
        this.enCours.set(false);
        this.formulaireOuvert.set(false);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  supprimer(a: AvancePaie): void {
    this.service.supprimerAvance(a.id).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private vide() {
    return { employeId: null as number | null, dateAvance: new Date().toISOString().slice(0, 10), montant: 0, moisRetenue: mois(), motif: '' };
  }
}
