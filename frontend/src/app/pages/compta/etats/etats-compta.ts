import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Bilan, LigneEtat } from '../../../core/models/compta';
import { ComptaService } from '../../../core/services/compta.service';
import { enregistrerFichier } from '../../../core/services/rapport.service';
import { dateIso } from '../../../shared/periodes';

/** Compte de resultat de la periode et bilan a une date, au format SYSCOHADA. */
@Component({
  selector: 'app-etats-compta',
  imports: [FormsModule, DecimalPipe],
  templateUrl: './etats-compta.html',
  styleUrl: '../_compta.scss'
})
export class EtatsCompta implements OnInit {
  private readonly service = inject(ComptaService);

  readonly onglet = signal<'resultat' | 'bilan'>('resultat');
  readonly resultat = signal<LigneEtat[]>([]);
  readonly bilan = signal<Bilan | null>(null);
  readonly erreur = signal<string | null>(null);

  du = `${new Date().getFullYear()}-01-01`;
  au = dateIso(new Date());

  ngOnInit(): void {
    this.charger();
  }

  choisir(o: 'resultat' | 'bilan'): void {
    this.onglet.set(o);
    this.charger();
  }

  charger(): void {
    this.erreur.set(null);
    if (this.onglet() === 'resultat') {
      this.service.resultat({ du: this.du, au: this.au }).subscribe({
        next: (r) => this.resultat.set(r),
        error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
      });
    } else {
      this.service.bilan(this.au).subscribe({
        next: (b) => this.bilan.set(b),
        error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
      });
    }
  }

  exporter(format: 'xlsx' | 'pdf'): void {
    this.service.exporter(this.onglet(), format, { du: this.du, au: this.au }).subscribe({
      next: (f) => enregistrerFichier(f),
      error: () => this.erreur.set('Export impossible.')
    });
  }
}
