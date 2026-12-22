import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Tva } from '../../../core/models/compta';
import { libelleMois } from '../../../core/models/paie';
import { ComptaService } from '../../../core/services/compta.service';
import { enregistrerFichier } from '../../../core/services/rapport.service';

/** TVA du mois : collectee sur les ventes, deductible sur les achats, montant a payer ou credit. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-tva-compta',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe],
  templateUrl: './tva-compta.html',
  styleUrl: '../_compta.scss'
})
export class TvaCompta implements OnInit {
  private readonly service = inject(ComptaService);

  readonly libelleMois = libelleMois;
  readonly tva = signal<Tva | null>(null);
  readonly erreur = signal<string | null>(null);
  mois = new Date().toISOString().slice(0, 7);

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.erreur.set(null);
    this.service.tva(this.mois).subscribe({
      next: (t) => this.tva.set(t),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  exporter(format: 'xlsx' | 'pdf'): void {
    this.service.exporter('tva', format, { mois: this.mois }).subscribe({
      next: (f) => enregistrerFichier(f),
      error: () => this.erreur.set('Export impossible.')
    });
  }
}
