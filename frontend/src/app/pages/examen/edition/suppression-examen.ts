import { Injectable, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { QuestionExamen } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Suppression confirmee de l'examen ou d'une question. */
@Injectable()
export class SuppressionExamen {
  private readonly service = inject(ExamenService);
  private readonly router = inject(Router);
  private readonly examen = inject(ExamenEdite);

  readonly aSupprimer = signal<'examen' | QuestionExamen | null>(null);

  confirmerSuppression(): void {
    const cible = this.aSupprimer();
    const d = this.examen.detail();
    if (!cible || !d) {
      return;
    }
    if (cible === 'examen') {
      this.service.supprimerExamen(d.resume.id).subscribe({
        next: () => this.router.navigate(['/examen/examens']),
        error: (e) => {
          this.aSupprimer.set(null);
          this.examen.erreur.set(e?.error?.message ?? 'Suppression impossible.');
        }
      });
    } else {
      this.service.supprimerQuestion(d.resume.id, cible.id).subscribe({
        next: () => {
          this.aSupprimer.set(null);
          this.examen.charger(d.resume.id);
        },
        error: (e) => {
          this.aSupprimer.set(null);
          this.examen.erreur.set(e?.error?.message ?? 'Suppression impossible.');
        }
      });
    }
  }
}
