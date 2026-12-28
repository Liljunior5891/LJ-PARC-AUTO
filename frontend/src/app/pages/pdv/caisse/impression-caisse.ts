import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { BonRetrait } from '../../../core/models/lieux';
import { BonLivraison, RetourClient } from '../../../core/models/materiaux';
import { Ticket } from '../../../core/models/pdv';
import { LieuxService } from '../../../core/services/lieux.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { SocieteService } from '../../../core/services/societe.service';
import { imprimerTicket } from '../../../shared/ticket-pdv';
import { AvisCaisse } from './avis-caisse';
import { ReglagesCaisse } from './reglages-caisse';

/** Les documents remis au client : recu, facture et bons. */
@Injectable()
export class ImpressionCaisse {
  private readonly societes = inject(SocieteService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly lieuxService = inject(LieuxService);
  private readonly horsLigne = inject(PdvHorsLigneService);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Format des documents choisi par l'administrateur, affiche sur le bouton de la facture. */
  readonly formatDocuments = signal<'A4' | 'A5'>('A4');

  lireFormat(): void {
    this.horsLigne.avecCopie('societe', this.societes.lire())
      .subscribe({ next: (s) => this.formatDocuments.set(s.formatDocuments ?? 'A4') });
  }

  recu(ticket: Ticket): void {
    // Le parametrage complet porte l'adresse et le NIF imprimes en tete du recu (copie de l'appareil hors ligne).
    // Commerce general : recu en plus gros caracteres, avec la mention de non-reprise des reglages.
    const options = this.reglages.materiaux ? { grand: true, mentionNonRetour: this.reglages.valeurs()?.mentionNonRetour } : {};
    this.horsLigne.avecCopie('societe', this.societes.lire()).subscribe({
      next: (societe) => imprimerTicket(ticket, societe, options),
      error: () => imprimerTicket(ticket, null, options)
    });
  }

  /** Facture A4 de la vente, ouverte dans un nouvel onglet pour l'imprimer ou l'enregistrer. */
  facture(ticket: Ticket): void {
    this.ouvrir(this.materiauxService.facturePdf(ticket.id), 'Facture indisponible.');
  }

  retrait(b: BonRetrait): void {
    this.ouvrir(this.lieuxService.retraitPdf(b.id), 'Bon de retrait indisponible.');
  }

  retour(r: RetourClient): void {
    this.ouvrir(this.materiauxService.retourPdf(r.id), 'Bon de retour indisponible.');
  }

  livraison(b: BonLivraison, refus: (message: string) => void): void {
    this.ouvrir(this.materiauxService.bonPdf(b.id), 'Bon de livraison ' + b.numero + ' indisponible.', refus);
  }

  /** Une partie de la vente a ete emportee et il en reste a livrer : un premier bon existe. */
  aUnBon(t: Ticket): boolean {
    const emporte = (l: Ticket['lignes'][number]) => l.quantiteLivree ?? l.quantite;
    return t.lignes.some((l) => l.quantite - emporte(l) > 0) && t.lignes.some((l) => emporte(l) > 0);
  }

  premierBonDeLivraison(t: Ticket): void {
    this.materiauxService.bonsDeLaVente(t.id).subscribe({
      next: (bons) => {
        if (bons.length) {
          this.materiauxService.bonPdf(bons[0].id).subscribe({ next: (pdf) => this.materiauxService.ouvrirPdf(pdf) });
        }
      },
      error: () => this.avis.signaler('Bon de livraison indisponible.')
    });
  }

  private ouvrir(document: Observable<Blob>, siAbsent: string, refus = (m: string) => this.avis.signaler(m)): void {
    document.subscribe({ next: (pdf) => this.materiauxService.ouvrirPdf(pdf), error: () => refus(siAbsent) });
  }
}
