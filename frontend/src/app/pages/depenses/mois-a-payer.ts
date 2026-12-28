import { Injectable, inject, signal } from '@angular/core';
import { MoisAPayerParc } from '../../core/models/finance';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { datesDePeriode } from '../../shared/periodes';
import { MessagesDepenses } from './messages-depenses';

/** Les mois dus des depenses recurrentes, et leur paiement. */
@Injectable()
export class MoisAPayer {
  private readonly charges = inject(ChargesParcService);
  private readonly messages = inject(MessagesDepenses);

  readonly aPayer = signal<MoisAPayerParc[]>([]);
  readonly moisAPayer = signal<MoisAPayerParc | null>(null);
  paiement = { dateDepense: datesDePeriode('AUJOURDHUI').du, montant: 0, modePaiement: null as string | null, reference: '', aPayer: false };

  chargerAPayer(): void {
    this.charges.aPayer().subscribe({ next: (l) => this.aPayer.set(l) });
  }

  ouvrirPaiement(m: MoisAPayerParc): void {
    this.paiement = { dateDepense: datesDePeriode('AUJOURDHUI').du, montant: m.montant, modePaiement: m.modePaiement ?? null, reference: '', aPayer: false };
    this.messages.erreurModale.set(null);
    this.moisAPayer.set(m);
  }

  payer(): void {
    const m = this.moisAPayer();
    if (!m) {
      return;
    }
    this.charges.payer(m.recurrenteId, {
      periode: m.periode, dateDepense: this.paiement.dateDepense, montant: this.paiement.montant,
      modePaiement: (this.paiement.modePaiement || null) as never, reference: this.paiement.reference || undefined,
      aPayer: this.paiement.aPayer
    }).subscribe({
      next: (d) => {
        this.moisAPayer.set(null);
        this.messages.succes.set(`${m.libelle} (${m.periodeLibelle}) : depense ${d.numero} enregistree`
          + (d.statut === 'ATTENTE_ADMIN' ? ", en attente de l'administrateur." : '.'));
        this.chargerAPayer();
      },
      error: (e) => this.messages.erreurModale.set(e?.error?.message ?? 'Paiement impossible.')
    });
  }
}
