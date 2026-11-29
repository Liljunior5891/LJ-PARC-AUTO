import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { Etablissement, ExamenResume, LIBELLES_PHASE, LIBELLES_TYPE_EXAMEN, PhaseExamen } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { SelecteurEtablissement } from '../selecteur-etablissement';

/** Examens d'un etablissement : brouillons, a venir, en cours, termines. */
@Component({
  selector: 'app-examens-liste',
  imports: [FormsModule, RouterLink, DatePipe, SelecteurEtablissement],
  templateUrl: './examens-liste.html',
  styleUrl: './examens-liste.scss'
})
export class ExamensListe {
  private readonly service = inject(ExamenService);
  private readonly auth = inject(AuthService);

  readonly etablissement = signal<Etablissement | null>(null);
  readonly aucunEtablissement = signal(false);
  readonly examens = signal<ExamenResume[]>([]);
  readonly recherche = signal('');
  readonly phase = signal<PhaseExamen | ''>('');
  readonly erreur = signal<string | null>(null);
  readonly libellesPhase = LIBELLES_PHASE;
  readonly libellesType = LIBELLES_TYPE_EXAMEN;
  readonly peutCreer = this.auth.aRole('ADMIN', 'PROF');
  readonly peutCorriger = this.auth.aRole('ADMIN', 'PROF', 'CORRECTEUR');

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.examens().filter((e) => (!this.phase() || e.phase === this.phase())
      && (!q || [e.titre, e.matiere, e.auteur, ...e.classes.map((c) => c.nom)].some((v) => v?.toLowerCase().includes(q))));
  });

  readonly enCours = computed(() => this.examens().filter((e) => e.phase === 'OUVERT').length);

  changer(e: Etablissement | null): void {
    this.etablissement.set(e);
    this.aucunEtablissement.set(!e);
    this.examens.set([]);
    if (e) {
      this.service.examens(e.id).subscribe({
        next: (l) => this.examens.set(l),
        error: (err) => this.erreur.set(err?.error?.message ?? 'Chargement impossible.')
      });
    }
  }

  phases(): PhaseExamen[] {
    return ['BROUILLON', 'A_VENIR', 'OUVERT', 'TERMINE', 'CLOS'];
  }
}
