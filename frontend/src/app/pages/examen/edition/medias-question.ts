import { Injectable, inject, signal } from '@angular/core';
import { QuestionExamen } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Le media joint a une question. */
@Injectable()
export class MediasQuestion {
  private readonly service = inject(ExamenService);
  private readonly examen = inject(ExamenEdite);

  readonly apercuMedia = signal<{ url: string; nature: string } | null>(null);

  joindre(x: QuestionExamen, evenement: Event): void {
    const d = this.examen.detail();
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!d || !fichier) {
      return;
    }
    this.service.joindreMedia(d.resume.id, x.id, fichier).subscribe({
      next: () => this.examen.charger(d.resume.id),
      error: (e) => this.examen.erreur.set(e?.error?.message ?? 'Envoi du fichier impossible.')
    });
  }

  retirerMedia(x: QuestionExamen): void {
    const d = this.examen.detail();
    if (d) {
      this.service.retirerMedia(d.resume.id, x.id).subscribe({ next: () => this.examen.charger(d.resume.id) });
    }
  }

  voirMedia(x: QuestionExamen): void {
    const d = this.examen.detail();
    if (!d || !x.mediaNature) {
      return;
    }
    this.service.media(d.resume.id, x.id).subscribe({
      next: (blob) => this.apercuMedia.set({ url: URL.createObjectURL(blob), nature: x.mediaNature! })
    });
  }

  fermerApercu(): void {
    const a = this.apercuMedia();
    if (a) {
      URL.revokeObjectURL(a.url);
    }
    this.apercuMedia.set(null);
  }
}
