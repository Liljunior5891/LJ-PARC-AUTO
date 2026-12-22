import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Evaluation, LigneSaisie, Saisie } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Devoirs, interrogations et compositions d'une classe sur la periode, et saisie des notes. */
@Component({
  selector: 'app-notes-ecole',
  imports: [FormsModule, DecimalPipe, DatePipe, Modale, ChoixEcole],
  templateUrl: './notes-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class NotesEcole {
  private readonly service = inject(EcoleService);
  private readonly auth = inject(AuthService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = this.auth.aRole('ADMIN');

  readonly evaluations = signal<Evaluation[]>([]);
  readonly erreur = signal<string | null>(null);
  /** Cours du prof connecte (classe, matiere) ; vide pour l'administrateur, qui saisit partout. */
  readonly mesCours = signal<{ classeId: number; matiereId: number }[]>([]);
  readonly matiereFiltre = signal<number | null>(null);

  readonly matieresSaisissables = computed(() => {
    const classe = this.ctx.classeId();
    if (this.admin) {
      return this.ctx.matieres();
    }
    const ids = new Set(this.mesCours().filter((c) => c.classeId === classe).map((c) => c.matiereId));
    return this.ctx.matieres().filter((m) => ids.has(m.id));
  });
  readonly visibles = computed(() => this.evaluations().filter((e) => !this.matiereFiltre() || e.matiereId === this.matiereFiltre()));

  // --- evaluation
  readonly ouvert = signal(false);
  readonly fiche = signal<Evaluation | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  formulaire = this.vide();

  // --- saisie
  readonly saisie = signal<Saisie | null>(null);
  readonly lignes = signal<LigneSaisie[]>([]);
  readonly erreurSaisie = signal<string | null>(null);
  readonly enregistre = signal(false);

  constructor() {
    if (!this.admin && this.auth.aRole('PROF')) {
      this.service.mesCours().subscribe({ next: (l) => this.mesCours.set(l), error: () => this.mesCours.set([]) });
    }
  }

  charger(): void {
    const c = this.ctx.classeId(), p = this.ctx.periodeId();
    if (!c || !p) {
      this.evaluations.set([]);
      return;
    }
    this.service.evaluations(c, p).subscribe({
      next: (l) => this.evaluations.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  private vide() {
    return { matiereId: null as number | null, type: 'CLASSE' as 'CLASSE' | 'COMPOSITION', libelle: '', dateEvaluation: new Date().toISOString().slice(0, 10),
      bareme: 20, poids: 1 };
  }

  ouvrir(e: Evaluation | null): void {
    this.fiche.set(e);
    this.erreurFormulaire.set(null);
    this.formulaire = e ? { matiereId: e.matiereId, type: e.type, libelle: e.libelle, dateEvaluation: e.dateEvaluation, bareme: e.bareme, poids: e.poids }
      : { ...this.vide(), matiereId: this.matiereFiltre() ?? this.matieresSaisissables()[0]?.id ?? null };
    this.ouvert.set(true);
  }

  enregistrer(): void {
    const f = this.formulaire;
    this.service.enregistrerEvaluation(this.fiche()?.id ?? null, { classeId: this.ctx.classeId(), periodeId: this.ctx.periodeId(), matiereId: f.matiereId,
      type: f.type, libelle: f.libelle, dateEvaluation: f.dateEvaluation, bareme: f.bareme, poids: f.poids }).subscribe({
      next: (r) => {
        this.ouvert.set(false);
        this.charger();
        const id = this.fiche()?.id ?? (r as { id: number }).id;
        this.saisir(id);
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(): void {
    const e = this.fiche();
    if (!e || !window.confirm(`Supprimer « ${e.libelle} » et toutes ses notes ?`)) {
      return;
    }
    this.service.supprimerEvaluation(e.id).subscribe({
      next: () => {
        this.ouvert.set(false);
        this.charger();
      },
      error: (x) => this.erreurFormulaire.set(x?.error?.message ?? 'Suppression impossible.')
    });
  }

  peutSaisir(e: Evaluation): boolean {
    return this.admin || this.mesCours().some((c) => c.classeId === e.classeId && c.matiereId === e.matiereId);
  }

  saisir(id: number): void {
    this.erreurSaisie.set(null);
    this.enregistre.set(false);
    this.service.saisie(id).subscribe({
      next: (s) => {
        this.saisie.set(s);
        this.lignes.set(s.lignes.map((l) => ({ ...l })));
        setTimeout(() => document.querySelector<HTMLInputElement>('input.note')?.focus());
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture impossible.')
    });
  }

  /** Entree passe a l'eleve suivant. */
  suivant(evenement: Event, index: number): void {
    evenement.preventDefault();
    document.querySelectorAll<HTMLInputElement>('input.note')[index + 1]?.focus();
  }

  enregistrerNotes(): void {
    const s = this.saisie();
    if (!s) {
      return;
    }
    this.service.enregistrerNotes(s.evaluation.id, this.lignes().map((l) => ({ eleveId: l.eleveId, note: l.absent ? null : l.note, absent: l.absent }))).subscribe({
      next: (maj) => {
        this.saisie.set(maj);
        this.enregistre.set(true);
        this.charger();
      },
      error: (e) => this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
