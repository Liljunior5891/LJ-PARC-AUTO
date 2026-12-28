import { Injectable, inject, signal } from '@angular/core';
import { Depense } from '../../core/models/finance';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { FicheDepense } from './fiche-depense';
import { ListeDepenses } from './liste-depenses';
import { MessagesDepenses } from './messages-depenses';

/** L'approbation des depenses par l'administrateur. */
@Injectable()
export class ValidationDepenses {
  private readonly charges = inject(ChargesParcService);
  private readonly fiche = inject(FicheDepense);
  private readonly liste = inject(ListeDepenses);
  private readonly messages = inject(MessagesDepenses);

  readonly aValider = signal<Depense[]>([]);
  readonly validationActive = signal(false);
  readonly envoi = signal(false);
  readonly aRefuser = signal<Depense | null>(null);

  chargerAValider(): void {
    this.charges.aValider().subscribe({ next: (l) => this.aValider.set(l) });
  }

  valider(d: Depense): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.charges.valider(d.id).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.fiche.detail.set(null);
        this.messages.succes.set(`Depense ${r.numero} approuvee : elle compte dans les resultats.`);
        this.chargerAValider();
        this.liste.filtrer();
      },
      error: (e) => {
        this.envoi.set(false);
        this.messages.erreur.set(e?.error?.message ?? 'Validation impossible.');
      }
    });
  }

  demanderRefus(d: Depense): void {
    this.fiche.motif = '';
    this.messages.erreurModale.set(null);
    this.aRefuser.set(d);
  }

  refuser(): void {
    const d = this.aRefuser();
    if (!d || !this.fiche.motif.trim()) {
      return;
    }
    this.charges.refuser(d.id, this.fiche.motif.trim()).subscribe({
      next: (r) => {
        this.aRefuser.set(null);
        this.fiche.detail.set(null);
        this.messages.succes.set(`Depense ${r.numero} refusee.`);
        this.chargerAValider();
        this.liste.filtrer();
      },
      error: (e) => this.messages.erreurModale.set(e?.error?.message ?? 'Refus impossible.')
    });
  }

  basculerValidation(active: boolean): void {
    this.charges.modifierReglages(active).subscribe({
      next: (r) => {
        this.validationActive.set(r.validationDepenses);
        this.messages.succes.set(r.validationDepenses
          ? 'Validation activee : les depenses du gestionnaire attendront votre approbation.'
          : 'Validation desactivee : les depenses comptent des leur saisie.');
      },
      error: (e) => this.messages.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
