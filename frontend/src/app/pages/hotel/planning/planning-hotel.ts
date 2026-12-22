import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Chambre, Reservation, STATUTS_RESERVATION, StatutReservation } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { FicheSejour } from '../fiche-sejour';
import { FormulaireReservation } from '../formulaire-reservation';

const JOURS = 14;
const iso = (d: Date) => d.toLocaleDateString('sv-SE');
const plus = (date: string, n: number) => { const d = new Date(date + 'T00:00:00'); d.setDate(d.getDate() + n); return iso(d); };

interface Bande { r: Reservation; debut: number; duree: number; }

/** Planning des chambres sur deux semaines : une ligne par chambre, une bande par sejour. */
@Component({
  selector: 'app-planning-hotel',
  imports: [DatePipe, FicheSejour, FormulaireReservation],
  templateUrl: './planning-hotel.html',
  styleUrl: '../_hotel.scss'
})
export class PlanningHotel implements OnInit {
  private readonly service = inject(HotelService);
  readonly statuts = STATUTS_RESERVATION;
  readonly legende: StatutReservation[] = ['CONFIRMEE', 'EN_ATTENTE_PAIEMENT', 'EN_COURS', 'TERMINEE'];
  readonly aujourdhui = iso(new Date());
  readonly debut = signal(this.aujourdhui);
  readonly chambres = signal<Chambre[]>([]);
  readonly reservations = signal<Reservation[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly ficheId = signal<number | null>(null);
  readonly nouvelle = signal<{ chambreId: number; arrivee: string } | null>(null);

  readonly jours = computed(() => Array.from({ length: JOURS }, (_, i) => plus(this.debut(), i)));
  /** Bandes par chambre, coupees aux bords de la fenetre affichee. */
  readonly lignes = computed(() => {
    const d0 = this.debut();
    const fin = plus(d0, JOURS);
    const jour = (d: string) => Math.round((new Date(d + 'T00:00:00').getTime() - new Date(d0 + 'T00:00:00').getTime()) / 864e5);
    return this.chambres().filter((c) => c.actif).map((c) => ({
      chambre: c,
      bandes: this.reservations().filter((r) => r.chambreId === c.id && r.arrivee < fin && r.depart > d0).map((r): Bande => {
        const a = Math.max(0, jour(r.arrivee));
        const b = Math.min(JOURS, jour(r.depart));
        return { r, debut: a, duree: Math.max(1, b - a) };
      })
    }));
  });

  ngOnInit(): void {
    this.charger();
  }

  decaler(n: number): void {
    this.debut.set(n === 0 ? this.aujourdhui : plus(this.debut(), n));
    this.charger();
  }

  charger(): void {
    this.service.planning(this.debut(), plus(this.debut(), JOURS)).subscribe({
      next: (p) => { this.chambres.set(p.chambres); this.reservations.set(p.reservations); },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Planning indisponible.')
    });
  }

  /** Clic sur une case libre : nouvelle reservation sur cette chambre et ce jour (pas dans le passe). */
  caseLibre(c: Chambre, jour: string): void {
    if (jour >= this.aujourdhui && c.etat !== 'HORS_SERVICE') {
      this.nouvelle.set({ chambreId: c.id, arrivee: jour });
    }
  }

  creee(r: Reservation): void {
    this.nouvelle.set(null);
    this.ficheId.set(r.id);
    this.charger();
  }

  weekend(d: string): boolean {
    const j = new Date(d + 'T00:00:00').getDay();
    return j === 5 || j === 6;
  }
}
