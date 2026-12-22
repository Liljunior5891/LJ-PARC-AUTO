import { Injectable, computed, inject, signal } from '@angular/core';
import { MODES_PAIEMENT_PDV, MODE_CHAMBRE } from '../core/models/pdv';
import { SejourOuvert } from '../core/models/hotel';
import { HotelService } from '../core/services/hotel.service';

/** Nom porte par la commande d'une chambre : la cuisine sait ou livrer, la caisse retrouve le sejour. */
export const nomDeChambre = (s: SejourOuvert) => `Ch. ${s.chambre} - ${s.client}`.slice(0, 80);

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
  charger(pret?: () => void): void {
    this.hotel.noteDeChambre().subscribe({
      next: (e) => {
        this.actif.set(e.actif);
        this.sejours.set(e.sejours);
        if (!e.sejours.some((s) => s.id === this.sejourId())) {
          this.sejourId.set(null);
        }
        pret?.();
      },
      error: () => this.actif.set(false)
    });
  }

  /** « Commander » depuis la vue de l'hotel (?sejour=) : le nom a porter sur la commande. */
  nomDemande(sejour: string | null): string | null {
    const s = this.actif() && sejour ? this.sejours().find((x) => x.id === Number(sejour)) : undefined;
    return s ? nomDeChambre(s) : null;
  }

  /** Commande prise pour une chambre : son sejour est choisi d'avance ; vrai s'il est toujours en cours. */
  reconnaitre(nom: string | null | undefined): boolean {
    const s = this.actif() && nom ? this.sejours().find((x) => nomDeChambre(x) === nom.trim()) : undefined;
    if (s) {
      this.sejourId.set(s.id);
    }
    return !!s;
  }
}
