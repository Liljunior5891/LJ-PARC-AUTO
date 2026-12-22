import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { Chambre, FicheReservation, Reservation } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { Modale } from '../../../shared/modale';
import { FicheSejour } from '../fiche-sejour';
import { AccueilChambre } from './accueil-chambre';
import { PorteChambre, Situation, parEtage, situer } from './situation-chambre';

const iso = (d: Date) => d.toLocaleDateString('sv-SE');

/** L'hotel etage par etage : toucher une chambre reserve, accueille, encaisse ou fait partir. */
@Component({
  selector: 'app-vue-hotel',
  imports: [FormsModule, DatePipe, DecimalPipe, RouterLink, Modale, FicheSejour, AccueilChambre],
  templateUrl: './vue-hotel.html',
  styleUrls: ['../_hotel.scss', './vue-hotel.scss']
})
export class VueHotel implements OnInit {
  private readonly service = inject(HotelService);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly aujourdhui = iso(new Date());
  readonly demain = iso(new Date(Date.now() + 864e5));

  readonly jour = signal(this.aujourdhui);
  readonly recherche = signal('');
  readonly filtre = signal<Situation | null>(null);
  readonly chambres = signal<Chambre[]>([]);
  readonly reservations = signal<Reservation[]>([]);
  /** Prix de la nuit choisie, par type de chambre (week-end et saison compris). */
  readonly prix = signal<Record<number, number>>({});
  readonly etageChoisi = signal<string | null>(null);
  readonly charge = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly fiche = signal<{ id: number; arrivee: boolean } | null>(null);
  readonly libre = signal<PorteChambre | null>(null);
  readonly panne = signal<{ chambre: Chambre; motif: string | null } | null>(null);

  readonly libelles: Record<Situation, string> = {
    LIBRE: 'Libre', ARRIVEE: 'Arrivée', RESERVEE: 'Réservée', OCCUPEE: 'Occupée', DEPART: 'Départ', MENAGE: 'À nettoyer', PANNE: 'En panne'
  };
  readonly portes = computed(() => this.chambres().map((c) => situer(c, this.reservations(), this.jour(), this.aujourdhui)));
  readonly etages = computed(() => parEtage(this.portes()));
  /** Un filtre ou une recherche porte sur tout l'hotel, pas sur le seul etage ouvert. */
  readonly partout = computed(() => !!this.filtre() || !!this.recherche().trim());
  readonly etage = computed(() => this.etages().find((e) => e.libelle === this.etageChoisi()) ?? this.etages()[0]);
  readonly affiches = computed(() => this.partout()
    ? this.etages().map((e) => ({ ...e, portes: e.portes.filter((p) => this.repond(p)) })).filter((e) => e.portes.length)
    : [this.etage()]);
  readonly comptes = computed(() => (Object.keys(this.libelles) as Situation[])
    .map((code) => ({ code, nombre: this.portes().filter((p) => p.situation === code).length }))
    .filter((x) => x.nombre || x.code === 'LIBRE'));

  ngOnInit(): void {
    this.charger();
    this.chargerPrix();
  }

  /** Sans prix, la vue reste utilisable : il est redonne dans la fenetre d'accueil. */
  private chargerPrix(): void {
    const j = this.jour();
    const lendemain = new Date(j + 'T00:00:00');
    lendemain.setDate(lendemain.getDate() + 1);
    this.prix.set({});
    this.service.disponibilites(j, iso(lendemain), 1).subscribe({
      next: (l) => {
        if (j === this.jour()) {
          this.prix.set(Object.fromEntries(l.map((t) => [t.typeId, t.total])));
        }
      },
      error: () => undefined
    });
  }

  charger(): void {
    forkJoin([this.service.chambres(), this.service.reservations({ actives: true })]).subscribe({
      next: ([c, r]) => {
        this.chambres.set(c.filter((x) => x.actif));
        this.reservations.set(r);
        this.charge.set(true);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chambres indisponibles.')
    });
  }

  changerJour(j: string): void {
    this.jour.set(j && j >= this.aujourdhui ? j : this.aujourdhui);
    this.filtre.set(null);
    this.chargerPrix();
  }

  private repond(p: PorteChambre): boolean {
    const q = this.recherche().trim().toLowerCase();
    return (!this.filtre() || p.situation === this.filtre())
      && `${p.chambre.numero} ${p.reservation?.clientNom ?? ''}`.toLowerCase().includes(q);
  }

  ouvrirEtage(libelle: string): void {
    this.etageChoisi.set(libelle);
    this.filtre.set(null);
    this.recherche.set('');
  }

  libres(portes: PorteChambre[]): number {
    return portes.filter((p) => p.situation === 'LIBRE').length;
  }

  toucher(p: PorteChambre): void {
    this.erreur.set(null);
    this.succes.set(null);
    if (p.reservation) {
      this.fiche.set({ id: p.reservation.id,
        arrivee: p.situation === 'ARRIVEE' && p.reservation.statut === 'CONFIRMEE' && this.jour() === this.aujourdhui });
    } else if (p.situation === 'PANNE') {
      this.panne.set({ chambre: p.chambre, motif: p.chambre.note ?? null });
      this.service.taches().subscribe((l) => {
        const t = l.find((x) => x.chambreId === p.chambre.id && x.type === 'MAINTENANCE' && x.description);
        if (t && this.panne()?.chambre.id === p.chambre.id) {
          this.panne.set({ chambre: p.chambre, motif: t.description! });
        }
      });
    } else {
      this.libre.set(p);
    }
  }

  changerEtat(c: Chambre, etat: 'PROPRE' | 'SALE'): void {
    this.service.changerEtat(c.id, etat).subscribe({
      next: () => {
        this.panne.set(null);
        // La fenetre d'accueil reste ouverte : la saisie n'est pas perdue.
        this.libre.update((p) => p && { ...p, chambre: { ...p.chambre, etat } });
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Changement refusé.')
    });
  }

  installe(f: FicheReservation): void {
    this.libre.set(null);
    this.succes.set(`${f.reservation.clientNom} est installé en chambre ${f.reservation.chambre}.`);
    this.charger();
  }

  reserve(r: Reservation): void {
    this.libre.set(null);
    this.succes.set(`Chambre ${r.chambre} réservée pour ${r.clientNom}.`);
    this.charger();
  }
}
