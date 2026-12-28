import { Injectable, inject, signal } from '@angular/core';
import { Depense } from '../../core/models/finance';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { ListeDepenses } from './liste-depenses';
import { MessagesDepenses } from './messages-depenses';

/** La depense ouverte : justificatif et annulation. */
@Injectable()
export class FicheDepense {
  private readonly charges = inject(ChargesParcService);
  private readonly liste = inject(ListeDepenses);
  private readonly messages = inject(MessagesDepenses);

  // Fenetres
  readonly detail = signal<Depense | null>(null);

  readonly aAnnuler = signal<Depense | null>(null);
  motif = '';

  demanderAnnulation(d: Depense): void {
    this.motif = '';
    this.messages.erreurModale.set(null);
    this.aAnnuler.set(d);
  }

  annuler(): void {
    const d = this.aAnnuler();
    if (!d || !this.motif.trim()) {
      return;
    }
    this.charges.annuler(d.id, this.motif.trim()).subscribe({
      next: (r) => {
        this.aAnnuler.set(null);
        this.detail.set(null);
        this.messages.succes.set(`Depense ${r.numero} annulee : elle ne compte plus.`);
        this.liste.filtrer();
      },
      error: (e) => this.messages.erreurModale.set(e?.error?.message ?? 'Annulation impossible.')
    });
  }

  ouvrirJustificatif(d: Depense): void {
    this.charges.justificatif(d.id).subscribe({
      next: (b) => {
        const url = URL.createObjectURL(b);
        window.open(url, '_blank');
        setTimeout(() => URL.revokeObjectURL(url), 60000);
      },
      error: () => this.messages.erreur.set('Justificatif introuvable.')
    });
  }

  joindre(d: Depense, evenement: Event): void {
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!fichier) {
      return;
    }
    this.charges.joindre(d.id, fichier).subscribe({
      next: (r) => {
        this.messages.succes.set(`Justificatif joint a ${r.numero}.`);
        this.detail.set(r);
        this.liste.filtrer();
      },
      error: (e) => this.messages.erreur.set(e?.error?.message ?? 'Envoi du justificatif impossible.')
    });
  }
}
