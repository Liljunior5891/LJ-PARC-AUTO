import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Absence, CoursEdt, LigneFeuille, StatutAppel } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Appel d'une seance et suivi des absences et retards de la classe (justification par la vie scolaire). */
@Component({
  selector: 'app-appel-ecole',
  imports: [FormsModule, DatePipe, ChoixEcole, FiltrePeriode],
  templateUrl: './appel-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class AppelEcole implements OnInit {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly vieScolaire = inject(AuthService).aRole('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT');

  readonly onglet = signal<'appel' | 'absences'>('appel');
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  // --- appel
  date = new Date().toISOString().slice(0, 10);
  heureDebut = '08:00';
  heureFin = '10:00';
  matiereId: number | null = null;
  readonly feuille = signal<LigneFeuille[]>([]);
  readonly coursDuJour = signal<CoursEdt[]>([]);
  readonly compte = computed(() => ({
    absents: this.feuille().filter((l) => l.statut === 'ABSENT').length,
    retards: this.feuille().filter((l) => l.statut === 'RETARD').length
  }));

  // --- absences
  du = '';
  au = '';
  readonly absences = signal<Absence[]>([]);

  ngOnInit(): void {
    const p = datesDePeriode('CE_MOIS');
    this.du = p.du;
    this.au = p.au;
  }

  charger(): void {
    this.succes.set(null);
    const c = this.ctx.classeId();
    if (!c) {
      return;
    }
    this.service.cours({ classeId: c }).subscribe((l) => {
      this.coursDuJour.set(l.filter((x) => x.jour === this.jourDe(this.date)));
    });
    this.chargerFeuille();
    this.chargerAbsences();
  }

  private jourDe(d: string): number {
    const j = new Date(d + 'T00:00:00').getDay();
    return j === 0 ? 7 : j;
  }

  changerDate(): void {
    this.charger();
  }

  /** Un cours de l'emploi du temps remplit les heures et la matiere. */
  choisirCours(c: CoursEdt): void {
    this.heureDebut = c.heureDebut.slice(0, 5);
    this.heureFin = c.heureFin.slice(0, 5);
    this.matiereId = c.matiereId;
    this.chargerFeuille();
  }

  chargerFeuille(): void {
    const c = this.ctx.classeId();
    if (!c) {
      return;
    }
    this.service.feuille(c, this.date, this.heureDebut || null).subscribe({
      next: (l) => this.feuille.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  marquer(l: LigneFeuille, statut: StatutAppel): void {
    this.feuille.update((f) => f.map((x) => (x.eleveId === l.eleveId ? { ...x, statut, minutesRetard: statut === 'RETARD' ? x.minutesRetard ?? 10 : null } : x)));
  }

  minutes(l: LigneFeuille, v: number): void {
    this.feuille.update((f) => f.map((x) => (x.eleveId === l.eleveId ? { ...x, minutesRetard: v } : x)));
  }

  tousPresents(): void {
    this.feuille.update((f) => f.map((x) => ({ ...x, statut: 'PRESENT' as StatutAppel, minutesRetard: null })));
  }

  enregistrer(): void {
    this.erreur.set(null);
    this.service.faireAppel({ classeId: this.ctx.classeId()!, date: this.date, heureDebut: this.heureDebut || null, heureFin: this.heureFin || null,
      matiereId: this.matiereId, lignes: this.feuille().map((l) => ({ eleveId: l.eleveId, statut: l.statut, minutesRetard: l.minutesRetard })) }).subscribe({
      next: (r) => {
        this.succes.set(`Appel enregistré : ${this.compte().absents} absent(s), ${this.compte().retards} retard(s).`
          + (r.prevenus ? ` ${r.prevenus} parent(s) prévenu(s) par WhatsApp.` : ''));
        this.chargerAbsences();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  chargerAbsences(): void {
    const c = this.ctx.classeId();
    if (!c || !this.du || !this.au) {
      return;
    }
    this.service.absences(c, this.du, this.au).subscribe((l) => this.absences.set(l));
  }

  justifier(a: Absence): void {
    const motif = a.justifiee ? null : window.prompt(`Motif de la justification pour ${a.eleve} :`, a.motif ?? '');
    if (!a.justifiee && motif === null) {
      return;
    }
    this.service.justifier(a.id, !a.justifiee, motif).subscribe({
      next: () => this.chargerAbsences(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
