import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Encaissement, MODES_HOTEL, libelleModeHotel } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';
import { FicheSejour } from '../fiche-sejour';

/** Journal des encaissements de l'hotel, avec le total par mode. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-encaissements-hotel',
  imports: [IconeTrait, DecimalPipe, DatePipe, FiltrePeriode, FicheSejour],
  templateUrl: './encaissements-hotel.html',
  styleUrl: '../_hotel.scss'
})
export class EncaissementsHotel implements OnInit {
  private readonly service = inject(HotelService);
  readonly liste = signal<Encaissement[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly ficheId = signal<number | null>(null);
  readonly libelleMode = libelleModeHotel;
  du = '';
  au = '';

  readonly parMode = computed(() => MODES_HOTEL.map((m) => ({ ...m, total: this.liste()
    .filter((p) => p.statut === 'VALIDE' && p.mode === m.code).reduce((s, p) => s + p.montant, 0) })).filter((m) => m.total > 0));
  readonly total = computed(() => this.parMode().reduce((s, m) => s + m.total, 0));

  ngOnInit(): void {
    const p = datesDePeriode('CE_MOIS');
    this.du = p.du;
    this.au = p.au;
    this.charger();
  }

  charger(): void {
    this.service.encaissements(this.du, this.au).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }
}
