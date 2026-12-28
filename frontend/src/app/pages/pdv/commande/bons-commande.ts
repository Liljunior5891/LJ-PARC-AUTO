import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { CommandeDetail } from '../../../core/models/restauration';
import { TravailImpression } from '../../../core/models/restauration';
import { ImpressionService } from '../../../core/services/impression.service';
import { imprimerBonsCuisine } from '../../../shared/bon-cuisine';
import { CommandeOuverte } from './commande-ouverte';

/** Bons de preparation imprimes pour la commande (caisse seulement), et leur duplicata. */
@Injectable()
export class BonsCommande {
  private readonly impression = inject(ImpressionService);
  private readonly courante = inject(CommandeOuverte);

  /** Bons de preparation imprimes pour cette commande (caisse seulement). */
  readonly bons = signal<TravailImpression[]>([]);

  private bonsDe: string | null = null;

  readonly libellesBon: Record<TravailImpression['type'], string> = {
    BON: 'Bon', ANNULATION: 'Annulation', DUPLICATA: 'Duplicata', TEST: 'Essai'
  };

  constructor() {
    // Relus quand la commande change d'envois ou de lignes annulees.
    effect(() => {
      const c = this.courante.commande();
      if (c) {
        untracked(() => this.chargerBons(c));
      }
    });
  }

  /** Nouvel exemplaire d'un bon (DUPLICATA), imprime tout de suite ici s'il passe par le navigateur. */
  reimprimerBon(bon: TravailImpression): void {
    this.impression.duplicata(bon.id).subscribe({
      next: (copie) => {
        if (copie.imprimanteMode === 'NAVIGATEUR') {
          this.impression.prendre([copie.id]).subscribe({ next: (pris) => imprimerBonsCuisine(pris.map((t) => t.bon)) });
        } else {
          this.courante.information.set(`Duplicata envoye a ${copie.imprimanteNom}.`);
        }
        const c = this.courante.commande();
        if (c) {
          this.bonsDe = null;
          this.chargerBons(c);
        }
      },
      error: (e) => this.courante.erreur.set(this.courante.message(e, 'Reimpression impossible.'))
    });
  }

  /** Relit les bons quand la commande change d'envois ou de lignes annulees. */
  private chargerBons(c: CommandeDetail): void {
    if (!this.courante.peutEnvoyer || !c.resume.id) {
      this.bons.set([]);
      return;
    }
    const empreinte = c.resume.id + ':' + c.lignes.map((l) => l.id + l.statut).join(',');
    if (empreinte === this.bonsDe) {
      return;
    }
    this.bonsDe = empreinte;
    this.impression.deLaCommande(c.resume.id).subscribe({ next: (b) => this.bons.set(b), error: () => undefined });
  }
}
