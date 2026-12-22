import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Reservation, TypeDisponible } from '../../core/models/hotel';
import { HotelService } from '../../core/services/hotel.service';
import { ChampMontant } from '../../shared/champ-montant';
import { Modale } from '../../shared/modale';

const iso = (d: Date) => d.toLocaleDateString('sv-SE');
const plus = (date: string, n: number) => { const d = new Date(date + 'T00:00:00'); d.setDate(d.getDate() + n); return iso(d); };

/** Nouvelle reservation ou modification : dates et personnes, chambre libre, puis le client. */
@Component({
  selector: 'app-formulaire-reservation',
  imports: [FormsModule, DecimalPipe, Modale, ChampMontant],
  templateUrl: './formulaire-reservation.html',
  styleUrl: './_hotel.scss'
})
export class FormulaireReservation implements OnInit {
  private readonly service = inject(HotelService);

  /** Reservation a modifier ; absente : nouvelle reservation. */
  readonly reservation = input<Reservation | null>(null);
  readonly chambreInitiale = input<number | null>(null);
  readonly arriveeInitiale = input<string | null>(null);
  readonly enregistre = output<Reservation>();
  readonly ferme = output<void>();

  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly dispo = signal<TypeDisponible[]>([]);
  readonly arrivee = signal(iso(new Date()));
  readonly depart = signal(plus(iso(new Date()), 1));
  readonly personnes = signal(1);
  readonly chambreId = signal<number | null>(null);
  readonly nuits = computed(() => Math.max(0, Math.round((new Date(this.depart()).getTime() - new Date(this.arrivee()).getTime()) / 864e5)));
  /** Choix de chambres, avec la chambre actuelle de la reservation modifiee (prise par elle-meme). */
  readonly choix = computed(() => {
    const r = this.reservation();
    return this.dispo().map((t) => {
      const chambres = [...t.chambres];
      if (r && r.typeNom === t.nom && !chambres.some((c) => c.id === r.chambreId)) {
        chambres.unshift({ id: r.chambreId, numero: r.chambre, etage: null });
      }
      return { ...t, chambres };
    }).filter((t) => t.chambres.length);
  });
  readonly totalChoisi = computed(() => this.choix().find((t) => t.chambres.some((c) => c.id === this.chambreId()))?.total ?? null);

  client = { clientNom: '', telephone: '', email: '', nationalite: '', pieceType: '', pieceNumero: '', enfants: 0, remise: null as number | null, note: '' };

  get arrive(): boolean {
    return this.reservation()?.statut === 'EN_COURS';
  }

  ngOnInit(): void {
    const r = this.reservation();
    if (r) {
      this.arrivee.set(r.arrivee);
      this.depart.set(r.depart);
      this.personnes.set(r.adultes);
      this.chambreId.set(r.chambreId);
      this.client = { clientNom: r.clientNom, telephone: r.telephone ?? '', email: r.email ?? '', nationalite: r.nationalite ?? '',
        pieceType: r.pieceType ?? '', pieceNumero: r.pieceNumero ?? '', enfants: r.enfants, remise: null, note: r.note ?? '' };
    } else {
      if (this.arriveeInitiale()) {
        this.arrivee.set(this.arriveeInitiale()!);
        this.depart.set(plus(this.arriveeInitiale()!, 1));
      }
      this.chambreId.set(this.chambreInitiale());
    }
    this.chercher();
  }

  changerArrivee(v: string): void {
    this.arrivee.set(v);
    if (this.depart() <= v) {
      this.depart.set(plus(v, 1));
    }
    this.chercher();
  }

  chercher(): void {
    this.erreur.set(null);
    if (this.nuits() < 1) {
      this.dispo.set([]);
      return;
    }
    this.service.disponibilites(this.arrivee(), this.depart(), this.personnes()).subscribe({
      next: (l) => {
        this.dispo.set(l);
        if (this.chambreId() && !this.choix().some((t) => t.chambres.some((c) => c.id === this.chambreId()))) {
          this.chambreId.set(null);
        }
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Disponibilités introuvables.')
    });
  }

  enregistrer(): void {
    if (!this.chambreId() || !this.client.clientNom.trim()) {
      return;
    }
    const corps = {
      chambreId: this.chambreId(), arrivee: this.arrivee(), depart: this.depart(), adultes: this.personnes(), enfants: this.client.enfants || 0,
      clientNom: this.client.clientNom, telephone: this.client.telephone || null, email: this.client.email || null,
      nationalite: this.client.nationalite || null, pieceType: this.client.pieceType || null, pieceNumero: this.client.pieceNumero || null,
      remise: this.client.remise ?? (this.reservation() ? null : 0), note: this.client.note || null
    };
    this.enCours.set(true);
    this.erreur.set(null);
    const r = this.reservation();
    (r ? this.service.modifier(r.id, corps) : this.service.reserver(corps)).subscribe({
      next: (x) => { this.enCours.set(false); this.enregistre.emit(x); },
      error: (e) => { this.enCours.set(false); this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.'); }
    });
  }
}
