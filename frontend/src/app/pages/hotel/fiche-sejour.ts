import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import {
  FicheReservation, LocationFlotte, MODES_HOTEL, ModePaiementHotel, PIECES_IDENTITE, PaiementHotel, Prestation, STATUTS_RESERVATION,
  libelleModeHotel
} from '../../core/models/hotel';
import { Societe } from '../../core/models/parametrage';
import { HotelService } from '../../core/services/hotel.service';
import { SocieteService } from '../../core/services/societe.service';
import { ChampMontant } from '../../shared/champ-montant';
import { imprimerFactureSejour, imprimerRecuHotel } from '../../shared/documents-hotel';
import { Modale } from '../../shared/modale';
import { FormulaireReservation } from './formulaire-reservation';

type Panneau = null | 'arrivee' | 'extra' | 'paiement' | 'annuler';

/** Fiche d'une reservation : note du sejour, arrivee, extras, encaissements, depart et facture. */
@Component({
  selector: 'app-fiche-sejour',
  imports: [FormsModule, DecimalPipe, DatePipe, Modale, ChampMontant, FormulaireReservation],
  templateUrl: './fiche-sejour.html',
  styleUrl: './_hotel.scss'
})
export class FicheSejour implements OnInit {
  private readonly service = inject(HotelService);
  private readonly societes = inject(SocieteService);
  readonly admin = inject(AuthService).aRole('ADMIN');

  readonly reservationId = input.required<number>();
  readonly ferme = output<void>();
  /** Une action a change la reservation : la liste appelante se recharge. */
  readonly change = output<void>();

  readonly fiche = signal<FicheReservation | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly panneau = signal<Panneau>(null);
  readonly modification = signal(false);
  readonly prestations = signal<Prestation[]>([]);
  readonly locations = signal<LocationFlotte[]>([]);
  readonly noteDeChambre = signal(true);
  private societe: Partial<Societe> | null = null;

  readonly statuts = STATUTS_RESERVATION;
  readonly modes = MODES_HOTEL;
  readonly pieces = PIECES_IDENTITE;
  readonly libelleMode = libelleModeHotel;
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');

  readonly r = computed(() => this.fiche()?.reservation ?? null);
  readonly ouverte = computed(() => ['CONFIRMEE', 'EN_COURS', 'EN_ATTENTE_PAIEMENT'].includes(this.r()?.statut ?? ''));
  /** Depart prevu aujourd'hui (ou arrive et reparti le jour meme, une nuit due) : pas de recalcul. */
  readonly departAujourdhui = computed(() => {
    const r = this.r();
    if (!r) {
      return false;
    }
    const demain = new Date(Date.now() + 864e5).toLocaleDateString('sv-SE');
    return r.depart === this.aujourdhui || (r.arrivee === this.aujourdhui && r.depart === demain);
  });

  arrivee = { pieceType: 'CNI', pieceNumero: '', nationalite: '', forcer: false };
  extra = { source: 'prestation' as 'prestation' | 'libre' | 'vehicule', prestationId: null as number | null, locationId: null as number | null,
    libelle: '', quantite: 1, prixUnitaire: null as number | null };
  paiement = { montant: null as number | null, mode: 'ESPECES' as ModePaiementHotel, reference: '' };
  motif = '';
  chambreNonPrete = false;

  ngOnInit(): void {
    this.charger();
    this.service.prestations().subscribe((l) => this.prestations.set(l.filter((p) => p.actif)));
    this.service.reglages().subscribe((g) => this.noteDeChambre.set(g.modeExtras === 'NOTE_CHAMBRE'));
    this.societes.lire().subscribe((s) => (this.societe = s));
  }

  charger(): void {
    this.service.fiche(this.reservationId()).subscribe({
      next: (f) => this.fiche.set(f),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Réservation introuvable.')
    });
  }

  ouvrir(p: Panneau): void {
    this.erreur.set(null);
    this.succes.set(null);
    this.panneau.set(this.panneau() === p ? null : p);
    const r = this.r();
    if (p === 'arrivee' && r) {
      this.arrivee = { pieceType: r.pieceType || 'CNI', pieceNumero: r.pieceNumero ?? '', nationalite: r.nationalite ?? '', forcer: false };
      this.chambreNonPrete = false;
    }
    if (p === 'paiement') {
      this.paiement = { montant: this.fiche()?.folio.solde || null, mode: 'ESPECES', reference: '' };
    }
    if (p === 'extra') {
      this.extra = { source: 'prestation', prestationId: this.prestations()[0]?.id ?? null, locationId: null, libelle: '', quantite: 1, prixUnitaire: null };
      if (this.noteDeChambre()) {
        this.service.locationsFlotte().subscribe((l) => this.locations.set(l));
      }
    }
    if (p === 'annuler') {
      this.motif = '';
    }
  }

  private action<T>(obs: import('rxjs').Observable<T>, message: string, ensuite?: (x: T) => void): void {
    this.enCours.set(true);
    this.erreur.set(null);
    obs.subscribe({
      next: (x) => {
        this.enCours.set(false);
        this.succes.set(message);
        this.panneau.set(null);
        this.charger();
        this.change.emit();
        ensuite?.(x);
      },
      error: (e) => {
        this.enCours.set(false);
        const m: string = e?.error?.message ?? 'Action impossible.';
        this.erreur.set(m);
        if (m.includes("n'est pas encore prete")) {
          this.chambreNonPrete = true;
        }
      }
    });
  }

  faireArrivee(): void {
    this.action(this.service.arriver(this.reservationId(), this.arrivee), 'Arrivée enregistrée : bon séjour !');
  }

  ajouterExtra(): void {
    const x = this.extra;
    const corps = x.source === 'prestation' ? { prestationId: x.prestationId, quantite: x.quantite, prixUnitaire: x.prixUnitaire }
      : x.source === 'vehicule' ? { locationId: x.locationId, quantite: 1, prixUnitaire: x.prixUnitaire }
      : { libelle: x.libelle, quantite: x.quantite, prixUnitaire: x.prixUnitaire };
    this.action(this.service.ajouterExtra(this.reservationId(), corps), 'Ajouté à la note.');
  }

  choisirLocation(id: number | null): void {
    this.extra.locationId = id;
    this.extra.prixUnitaire = this.locations().find((l) => l.id === id)?.montantPropose ?? null;
  }

  retirerExtra(id: number): void {
    this.action(this.service.annulerExtra(id), 'Retiré de la note.');
  }

  encaisser(): void {
    if (!this.paiement.montant) {
      return;
    }
    this.action(this.service.encaisser(this.reservationId(), { montant: this.paiement.montant, mode: this.paiement.mode,
      reference: this.paiement.reference || null }), 'Paiement enregistré.', (p) => this.imprimerRecu(p));
  }

  annulerPaiement(p: PaiementHotel): void {
    const motif = window.prompt(`Motif de l'annulation du reçu ${p.numero} (remboursement, erreur...)`);
    if (motif?.trim()) {
      this.action(this.service.annulerPaiement(p.id, motif.trim()), 'Paiement annulé.');
    }
  }

  depart(): void {
    const r = this.r();
    if (!r) {
      return;
    }
    if (!this.departAujourdhui()) {
      if (!window.confirm(`Départ prévu le ${new Date(r.depart).toLocaleDateString('fr-FR')} : le client part aujourd'hui ? La note sera recalculée sur les nuits passées.`)) {
        return;
      }
      this.action(this.service.ajusterDepart(r.id), 'Date de départ ramenée à aujourd\'hui : vérifiez le solde puis validez le départ.');
      return;
    }
    this.action(this.service.partir(r.id), 'Départ enregistré : la chambre passe au ménage.', () => this.imprimerFacture());
  }

  noShow(): void {
    if (window.confirm('Le client n\'est pas venu : l\'acompte versé est gardé et la chambre libérée.')) {
      this.action(this.service.noShow(this.reservationId()), 'Marquée non venue.');
    }
  }

  annuler(): void {
    if (this.motif.trim()) {
      this.action(this.service.annuler(this.reservationId(), this.motif.trim()), 'Réservation annulée.');
    }
  }

  modifiee(): void {
    this.modification.set(false);
    this.succes.set('Réservation modifiée.');
    this.charger();
    this.change.emit();
  }

  imprimerFacture(): void {
    this.service.fiche(this.reservationId()).subscribe((f) => imprimerFactureSejour(f, this.societe));
  }

  imprimerRecu(p: PaiementHotel): void {
    this.service.fiche(this.reservationId()).subscribe((f) => imprimerRecuHotel(p, f, this.societe));
  }
}
