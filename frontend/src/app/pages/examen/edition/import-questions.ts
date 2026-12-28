import { Injectable, inject, signal } from '@angular/core';
import { ResultatImportQuestions } from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Import des questions depuis un fichier Excel. */
@Injectable()
export class ImportQuestions {
  private readonly service = inject(ExamenService);
  private readonly examen = inject(ExamenEdite);

  readonly importQuestions = signal<ResultatImportQuestions | null>(null);
  readonly importEnCours = signal(false);

  modeleQuestions(): void {
    this.service.modeleQuestions().subscribe({ next: (b) => telecharger(b, 'modele-questions.xlsx') });
  }

  importerQuestions(evt: Event): void {
    const champ = evt.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    const d = this.examen.detail();
    champ.value = '';
    if (!fichier || !d) {
      return;
    }
    this.importEnCours.set(true);
    this.importQuestions.set(null);
    this.service.importerQuestions(d.resume.id, fichier).subscribe({
      next: (r) => {
        this.importEnCours.set(false);
        this.importQuestions.set(r);
        if (r.creees) {
          this.service.examen(d.resume.id).subscribe((x) => this.examen.appliquer(x));
        }
      },
      error: (e) => {
        this.importEnCours.set(false);
        this.examen.erreur.set(e?.error?.message ?? 'Import impossible.');
      }
    });
  }
}
