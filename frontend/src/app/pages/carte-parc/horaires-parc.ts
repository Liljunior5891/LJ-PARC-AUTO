import { Injectable, inject, signal } from '@angular/core';
import { GpsService, HorairesService } from '../../core/services/gps.service';

/** Les heures de service, hors desquelles un mouvement declenche une alerte. */
@Injectable()
export class HorairesParc {
  private readonly service = inject(GpsService);

  readonly heures = Array.from({ length: 24 }, (_, h) => h);
  readonly horaires = signal<HorairesService | null>(null);
  readonly messageHoraires = signal<string | null>(null);

  enregistrerHoraires(): void {
    const h = this.horaires();
    if (!h) {
      return;
    }
    this.service.modifierHoraires({ heureDebut: +h.heureDebut, heureFin: +h.heureFin }).subscribe({
      next: (r) => {
        this.horaires.set({ ...r });
        this.messageHoraires.set(r.heureDebut === r.heureFin ? 'Alerte hors horaires desactivee.' : 'Horaires enregistres.');
      },
      error: (e) => this.messageHoraires.set(e?.error?.message ?? 'Enregistrement impossible')
    });
  }
}
