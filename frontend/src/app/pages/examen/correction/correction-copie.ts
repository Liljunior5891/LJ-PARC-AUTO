import { DecimalPipe } from '@angular/common';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  FicheCorrection,
  LIBELLES_ETAT_CORRECTION,
  QuestionCorrection,
  SaisieCorrection,
  SuggestionIa,
  libelleTypeQuestion
} from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { SaisieNombre } from '../../../shared/saisie-nombre';

interface Saisie {
  points: number | null;
  commentaire: string;
}

/**
 * Correction d'une copie : pour chaque question, la reponse de l'eleve, la
 * reponse attendue, les points proposes par la correction automatique, et la
 * saisie du correcteur. En arbitrage, les points des deux correcteurs.
 */
@Component({
  selector: 'app-correction-copie',
  imports: [SaisieNombre, FormsModule, RouterLink, DecimalPipe],
  templateUrl: './correction-copie.html',
  styleUrl: './correction.scss'
})
export class CorrectionCopie implements OnInit {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly detruit = inject(DestroyRef);

  readonly examenId = Number(this.route.snapshot.paramMap.get('id'));
  readonly fiche = signal<FicheCorrection | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly libellesEtat = LIBELLES_ETAT_CORRECTION;
  readonly libelleType = libelleTypeQuestion;
  saisies: Record<number, Saisie> = {};
  /** Aide de l'IA disponible sur le serveur ; suggestions recues par question. */
  readonly ia = signal(false);
  readonly suggestions = signal<Record<number, SuggestionIa>>({});
  readonly iaEnCours = signal<number | null>(null);

  ngOnInit(): void {
    this.service.iaActive().subscribe({ next: (r) => this.ia.set(r.active), error: () => this.ia.set(false) });
    this.route.paramMap.pipe(takeUntilDestroyed(this.detruit)).subscribe((p) => {
      this.charger(Number(p.get('copieId')));
    });
  }

  private charger(copieId: number): void {
    this.fiche.set(null);
    this.succes.set(null);
    this.service.ficheCorrection(copieId).subscribe({
      next: (f) => this.recevoir(f),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  private recevoir(f: FicheCorrection): void {
    this.fiche.set(f);
    this.erreur.set(null);
    this.saisies = {};
    for (const q of f.questions) {
      this.saisies[q.questionId] = { points: q.points ?? null, commentaire: q.commentaire ?? '' };
    }
  }

  total(): number {
    return Object.values(this.saisies).reduce((s, x) => s + (Number(x.points) || 0), 0);
  }

  /** Note sur le bareme de l'examen, d'apres les points saisis. */
  noteProvisoire(): number | null {
    const f = this.fiche();
    if (!f || !f.totalPoints) {
      return null;
    }
    return Math.round(this.total() * f.noteSur / f.totalPoints * 100) / 100;
  }

  restantes(): number {
    const f = this.fiche();
    return f ? f.questions.filter((q) => q.repondu && this.saisies[q.questionId]?.points == null).length : 0;
  }

  /** Redaction ou reponse courte : l'IA peut proposer des points et un commentaire. */
  aideIa(q: QuestionCorrection): boolean {
    return !q.automatique && q.type !== 'FICHIER' && q.repondu;
  }

  suggerer(q: QuestionCorrection): void {
    const f = this.fiche();
    if (!f) {
      return;
    }
    this.iaEnCours.set(q.questionId);
    this.service.suggestion(f.copieId, q.questionId).subscribe({
      next: (s) => {
        this.iaEnCours.set(null);
        this.suggestions.update((m) => ({ ...m, [q.questionId]: s }));
      },
      error: (e) => {
        this.iaEnCours.set(null);
        this.erreur.set(e?.error?.message ?? 'L\'IA n\'a pas repondu.');
      }
    });
  }

  reprendre(q: QuestionCorrection): void {
    const s = this.suggestions()[q.questionId];
    if (s) {
      this.saisies[q.questionId].points = s.points;
      this.saisies[q.questionId].commentaire = s.commentaire;
    }
  }

  mettre(q: QuestionCorrection, points: number): void {
    this.saisies[q.questionId].points = points;
  }

  enregistrer(terminer: boolean): void {
    const f = this.fiche();
    if (!f) {
      return;
    }
    const saisie: SaisieCorrection = { tour: f.tour, terminer, points: {} };
    for (const q of f.questions) {
      const s = this.saisies[q.questionId];
      const p = s.points === null || (s.points as unknown) === '' ? null : Number(s.points);
      saisie.points[q.questionId] = { points: p, commentaire: s.commentaire.trim() || null };
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.enregistrerCorrection(f.copieId, saisie).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.recevoir(r);
        if (terminer && r.suivante) {
          this.router.navigate(['/examen/examens', this.examenId, 'correction', r.suivante]);
        } else {
          this.succes.set(terminer ? 'Correction terminee.' : 'Brouillon enregistre.');
        }
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  ouvrirFichier(q: QuestionCorrection): void {
    const f = this.fiche();
    if (!f) {
      return;
    }
    this.service.fichierCopie(f.copieId, q.questionId).subscribe({
      next: (b) => {
        const url = URL.createObjectURL(b);
        window.open(url, '_blank', 'noopener');
        setTimeout(() => URL.revokeObjectURL(url), 60_000);
      },
      error: () => this.erreur.set('Fichier introuvable.')
    });
  }

  libelleTour(t: number): string {
    return t === 3 ? 'Arbitrage' : `Correcteur ${t}`;
  }
}
