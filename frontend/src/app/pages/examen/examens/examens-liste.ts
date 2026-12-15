import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { Etablissement, ExamenResume, LIBELLES_PHASE, LIBELLES_TYPE_EXAMEN, PhaseExamen } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { InstallationPriveeService } from '../../../core/services/installation-privee.service';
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
  /** Sur un kit de salle (installation privee) : lien vers l'import des examens. */
  protected readonly installation = inject(InstallationPriveeService);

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
    const p = this.phase();
    return this.examens().filter((e) => (!p || e.phase === p || (p === 'TERMINE' && e.phase === 'CLOS'))
      && (!q || [e.titre, e.matiere, e.auteur, ...e.classes.map((c) => c.nom)].some((v) => v?.toLowerCase().includes(q))));
  });

  /** Cartes du haut : un etat par carte ; un clic filtre la liste. */
  readonly cartes = computed(() => {
    const l = this.examens();
    const n = (p: PhaseExamen) => l.filter((e) => e.phase === p).length;
    const aCorriger = l.reduce((t, e) => t + (e.aCorriger ?? 0), 0);
    return [
      { phase: 'BROUILLON' as PhaseExamen, libelle: 'Brouillons', couleur: 'orange', nombre: n('BROUILLON'), detail: 'a publier',
        traces: ['M4 20h4l10-10-4-4L4 16z', 'M13.5 6.5l4 4'] },
      { phase: 'A_VENIR' as PhaseExamen, libelle: 'A venir', couleur: 'bleu', nombre: n('A_VENIR'), detail: 'programmes',
        traces: ['M3.5 7.5a2.5 2.5 0 0 1 2.5-2.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1-2.5 2.5H6a2.5 2.5 0 0 1-2.5-2.5z', 'M3.5 10h17M8 3v4M16 3v4'] },
      { phase: 'OUVERT' as PhaseExamen, libelle: 'En cours', couleur: 'vert', nombre: n('OUVERT'), detail: 'suivi en direct',
        traces: ['M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0', 'M12 7.5V12l3 2'] },
      { phase: 'TERMINE' as PhaseExamen, libelle: 'Termines', couleur: 'violet', nombre: n('TERMINE') + n('CLOS'),
        detail: aCorriger ? aCorriger + ' copie(s) a corriger' : 'tout est corrige', traces: ['M5 12l4 4 10-10'] }
    ];
  });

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
