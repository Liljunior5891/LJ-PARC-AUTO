import { Injectable, inject, signal } from '@angular/core';
import { Passation } from '../../../core/models/examen';
import { EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { CopieOuverte } from './copie-ouverte';

/** Images et sons du sujet : lus sur l'appareil si le sujet y est telecharge, sinon au serveur. */
@Injectable()
export class MediasPassation {
  private readonly service = inject(EspaceEleveService);
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);

  readonly medias = signal<Record<number, string>>({});

  chargerMedias(p: Passation): void {
    const h = this.copie.c?.horsLigne;
    for (const q of p.questions) {
      if (!q.mediaNature || this.medias()[q.id]) {
        continue;
      }
      const enLigne = () => {
        if (this.service.jeton && p.copieId > 0) {
          this.service.media(p.copieId, q.id).subscribe({
            next: (blob) => this.medias.update((m) => ({ ...m, [q.id]: URL.createObjectURL(blob) }))
          });
        }
      };
      if (!h) {
        enLigne();
        continue;
      }
      // Sujet telecharge : le media vient de l'appareil, sans reseau.
      this.horsLigne.media(h.examenId, q.id, h.cle, q.mediaNature).then((blob) => {
        if (blob) {
          this.medias.update((m) => ({ ...m, [q.id]: URL.createObjectURL(blob) }));
        } else {
          enLigne();
        }
      }).catch(enLigne);
    }
  }
}
