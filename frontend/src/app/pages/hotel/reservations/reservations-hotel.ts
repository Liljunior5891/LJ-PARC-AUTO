import { DatePipe, DecimalPipe, KeyValuePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { Reservation, STATUTS_RESERVATION, StatutReservation } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { datesDePeriode } from '../../../shared/periodes';
import { FicheSejour } from '../fiche-sejour';
import { FormulaireReservation } from '../formulaire-reservation';

/** Reservations et sejours : ceux en cours et a venir, ou ceux d'une periode d'arrivee. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-reservations-hotel',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe, KeyValuePipe, FiltrePeriode, FicheSejour, FormulaireReservation],
  templateUrl: './reservations-hotel.html',
  styleUrl: '../_hotel.scss'
})
export class ReservationsHotel implements OnInit {
  private readonly service = inject(HotelService);
  private readonly route = inject(ActivatedRoute);
  readonly statuts = STATUTS_RESERVATION;
  readonly liste = signal<Reservation[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly vue = signal<'actives' | 'periode'>('actives');
  readonly recherche = signal('');
  readonly statut = signal<StatutReservation | ''>('');
  readonly ficheId = signal<number | null>(null);
  readonly nouvelle = signal(false);
  du = '';
  au = '';

  readonly filtree = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.liste().filter((r) => (!this.statut() || r.statut === this.statut())
      && (!q || r.clientNom.toLowerCase().includes(q) || r.numero.toLowerCase().includes(q) || r.chambre.toLowerCase().includes(q)
        || (r.telephone ?? '').includes(q)));
  });
  readonly totaux = computed(() => {
    const l = this.filtree();
    return { nombre: l.length, total: l.reduce((s, r) => s + r.total, 0), paye: l.reduce((s, r) => s + r.paye, 0),
      solde: l.filter((r) => ['CONFIRMEE', 'EN_COURS', 'EN_ATTENTE_PAIEMENT'].includes(r.statut)).reduce((s, r) => s + r.solde, 0) };
  });

  ngOnInit(): void {
    const p = datesDePeriode('CE_MOIS');
    this.du = p.du;
    this.au = p.au;
    const id = Number(this.route.snapshot.queryParamMap.get('id'));
    if (id) {
      this.ficheId.set(id);
    }
    this.charger();
  }

  choisirVue(v: 'actives' | 'periode'): void {
    this.vue.set(v);
    this.statut.set('');
    this.charger();
  }

  charger(): void {
    const f = this.vue() === 'actives' ? { actives: true } : { du: this.du, au: this.au };
    this.service.reservations(f).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  creee(r: Reservation): void {
    this.nouvelle.set(false);
    this.ficheId.set(r.id);
    this.charger();
  }
}
