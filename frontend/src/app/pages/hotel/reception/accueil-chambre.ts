import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Chambre, FicheReservation, MODES_HOTEL, ModePaiementHotel, PIECES_IDENTITE, Reservation, TypeDisponible } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { SocieteService } from '../../../core/services/societe.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { imprimerTicketHotel } from '../../../shared/documents-hotel';
import { Modale } from '../../../shared/modale';

const plus = (date: string, n: number) => { const d = new Date(date + 'T00:00:00'); d.setDate(d.getDate() + n); return d.toLocaleDateString('sv-SE'); };

/** Chambre libre touchee sur la vue de l'hotel : installer le client present, ou reserver. */
@Component({
  selector: 'app-accueil-chambre',
  imports: [FormsModule, DatePipe, DecimalPipe, Modale, ChampMontant],
  templateUrl: './accueil-chambre.html',
  styleUrls: ['../_hotel.scss', './accueil-chambre.scss']
})
export class AccueilChambre implements OnInit {
  private readonly service = inject(HotelService);
  private readonly societes = inject(SocieteService);

  readonly chambre = input.required<Chambre>();
  readonly jour = input.required<string>();
  /** Aujourd'hui seulement : un client ne s'installe pas un autre jour. */
  readonly present = input(false);
  /** Prochaine reservation de la chambre : borne le nombre de nuits. */
  readonly suivante = input<Reservation | null>(null);
  readonly ferme = output<void>();
  readonly prete = output<void>();
  readonly installe = output<FicheReservation>();
  readonly reserve = output<Reservation>();

  readonly mode = signal<'PRESENT' | 'RESERVER'>('RESERVER');
  readonly nuits = signal(1);
  readonly adultes = signal(1);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly dispo = signal<TypeDisponible | null>(null);
  readonly details = signal(false);
  readonly depart = computed(() => plus(this.jour(), this.nuits()));
  readonly nuitsMax = computed(() => {
    const s = this.suivante();
    return s ? Math.round((new Date(s.arrivee + 'T00:00:00').getTime() - new Date(this.jour() + 'T00:00:00').getTime()) / 864e5) : 90;
  });
  readonly nonPrete = computed(() => this.present() && this.chambre().etat !== 'PROPRE');

  readonly pieces = PIECES_IDENTITE;
  readonly modes = MODES_HOTEL;
  client = { clientNom: '', telephone: '', email: '', nationalite: '', enfants: 0, remise: null as number | null, note: '' };
  piece = { pieceType: 'CNI', pieceNumero: '', forcer: false };
  paiement = { montant: null as number | null, mode: 'ESPECES' as ModePaiementHotel };

  ngOnInit(): void {
    this.mode.set(this.present() ? 'PRESENT' : 'RESERVER');
    this.chercher();
  }

  changerNuits(n: number): void {
    this.nuits.update((v) => Math.min(this.nuitsMax(), Math.max(1, v + n)));
    this.chercher();
  }

  changerAdultes(n: number): void {
    this.adultes.update((v) => Math.min(this.dispo()?.capacite ?? 20, Math.max(1, v + n)));
  }

  /** Prix des nuits, calcule par le serveur (week-end et saisons compris). */
  private chercher(): void {
    const depart = this.depart();
    this.service.disponibilites(this.jour(), depart, 1).subscribe({
      next: (l) => {
        if (depart === this.depart()) {
          this.dispo.set(l.find((t) => t.chambres.some((c) => c.id === this.chambre().id)) ?? null);
          this.erreur.set(this.dispo() ? null : 'Cette chambre n\'est pas libre sur toutes ces nuits.');
        }
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Prix indisponible.')
    });
  }

  valider(): void {
    const present = this.mode() === 'PRESENT';
    if (this.enCours() || !this.client.clientNom.trim() || (present && !this.piece.pieceNumero.trim())) {
      return;
    }
    const c = this.client;
    const reservation = {
      chambreId: this.chambre().id, arrivee: this.jour(), depart: this.depart(), adultes: this.adultes(), enfants: c.enfants || 0,
      clientNom: c.clientNom, telephone: c.telephone || null, email: c.email || null, nationalite: c.nationalite || null,
      remise: c.remise ?? 0, note: c.note || null
    };
    const refus = (e: { error?: { message?: string } }) => { this.enCours.set(false); this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.'); };
    this.enCours.set(true);
    this.erreur.set(null);
    if (!present) {
      this.service.reserver(reservation).subscribe({ next: (r) => this.reserve.emit(r), error: refus });
      return;
    }
    this.service.installer({ reservation, arrivee: this.piece, paiement: this.paiement.montant ? this.paiement : null }).subscribe({
      next: (f) => {
        const p = f.paiements[0];
        if (p) {
          this.societes.lire().subscribe((s) => imprimerTicketHotel(p, f, s));
        }
        this.installe.emit(f);
      },
      error: refus
    });
  }
}
