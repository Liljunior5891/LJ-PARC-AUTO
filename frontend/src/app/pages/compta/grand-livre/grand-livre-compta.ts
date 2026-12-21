import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CompteDuLivre, LigneBalance } from '../../../core/models/compta';
import { ComptaService } from '../../../core/services/compta.service';
import { enregistrerFichier } from '../../../core/services/rapport.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';

/** Grand livre (mouvements par compte) et balance generale. */
@Component({
  selector: 'app-grand-livre-compta',
  imports: [FormsModule, DecimalPipe, DatePipe, FiltrePeriode],
  templateUrl: './grand-livre-compta.html',
  styleUrl: '../_compta.scss'
})
export class GrandLivreCompta implements OnInit {
  private readonly service = inject(ComptaService);

  readonly onglet = signal<'balance' | 'livre'>('balance');
  readonly livre = signal<CompteDuLivre[]>([]);
  readonly balance = signal<LigneBalance[]>([]);
  readonly erreur = signal<string | null>(null);

  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  compte = '';

  readonly totaux = computed(() => {
    const t = { od: 0, oc: 0, md: 0, mc: 0, sd: 0, sc: 0 };
    for (const b of this.balance()) {
      t.od += b.ouvertureDebit;
      t.oc += b.ouvertureCredit;
      t.md += b.mouvementDebit;
      t.mc += b.mouvementCredit;
      t.sd += b.soldeDebit;
      t.sc += b.soldeCredit;
    }
    return t;
  });

  ngOnInit(): void {
    this.charger();
  }

  choisir(o: 'balance' | 'livre'): void {
    this.onglet.set(o);
    this.charger();
  }

  voirCompte(compte: string): void {
    this.compte = compte;
    this.choisir('livre');
  }

  charger(): void {
    this.erreur.set(null);
    const f = { du: this.du, au: this.au, compte: this.compte.trim() };
    if (this.onglet() === 'balance') {
      this.service.balance(f).subscribe({ next: (b) => this.balance.set(b), error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.') });
    } else {
      this.service.grandLivre(f).subscribe({ next: (l) => this.livre.set(l), error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.') });
    }
  }

  exporter(format: 'xlsx' | 'pdf'): void {
    const etat = this.onglet() === 'balance' ? 'balance' : 'grand-livre';
    this.service.exporter(etat, format, { du: this.du, au: this.au, compte: this.compte.trim() }).subscribe({
      next: (f) => enregistrerFichier(f),
      error: () => this.erreur.set('Export impossible.')
    });
  }
}
