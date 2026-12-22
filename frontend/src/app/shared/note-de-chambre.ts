import { Injectable, computed, inject, signal } from '@angular/core';
import { MODES_PAIEMENT_PDV, MODE_CHAMBRE } from '../core/models/pdv';
import { SejourOuvert } from '../core/models/hotel';
import { HotelService } from '../core/services/hotel.service';

/**
 * Note de chambre a la caisse : quand l'hotel est actif en mode « sur la note »,
 * la caisse propose la tuile « Chambre » et la liste des sejours en cours.
 */
@Injectable()
export class NoteDeChambreCaisse {
  private readonly hotel = inject(HotelService);
  readonly actif = signal(false);
  readonly sejours = signal<SejourOuvert[]>([]);
  readonly sejourId = signal<number | null>(null);
  readonly modes = computed(() => (this.actif() ? [...MODES_PAIEMENT_PDV, MODE_CHAMBRE] : MODES_PAIEMENT_PDV));

  /** Relit les sejours en cours ; sans module Hotel (ou hors ligne), la tuile reste cachee. */
  charger(): void {
    this.hotel.noteDeChambre().subscribe({
      next: (e) => {
        this.actif.set(e.actif);
        this.sejours.set(e.sejours);
        if (!e.sejours.some((s) => s.id === this.sejourId())) {
          this.sejourId.set(null);
        }
      },
      error: () => this.actif.set(false)
    });
  }
}
