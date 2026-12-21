import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { MoisCompta } from '../../../core/models/compta';
import { libelleMois } from '../../../core/models/paie';
import { ComptaService } from '../../../core/services/compta.service';

/** Cloture des mois : plus aucune ecriture n'entre dans un mois clos ; les operations tardives vont au mois ouvert suivant. */
@Component({
  selector: 'app-cloture-compta',
  imports: [DecimalPipe],
  templateUrl: './cloture-compta.html',
  styleUrl: '../_compta.scss'
})
export class ClotureCompta implements OnInit {
  private readonly service = inject(ComptaService);
  private readonly auth = inject(AuthService);

  readonly libelleMois = libelleMois;
  readonly mois = signal<MoisCompta[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly admin = this.auth.aRole('ADMIN');
  readonly courant = new Date().toISOString().slice(0, 7);

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.service.mois().subscribe({
      next: (m) => this.mois.set(m),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  cloturer(m: MoisCompta): void {
    this.erreur.set(null);
    this.service.cloturer(m.mois).subscribe({
      next: () => {
        this.succes.set(`${libelleMois(m.mois)} est clôturé.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Clôture impossible.')
    });
  }

  rouvrir(m: MoisCompta): void {
    this.erreur.set(null);
    this.service.rouvrir(m.mois).subscribe({
      next: () => {
        this.succes.set(`${libelleMois(m.mois)} est rouvert.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Réouverture impossible.')
    });
  }
}
