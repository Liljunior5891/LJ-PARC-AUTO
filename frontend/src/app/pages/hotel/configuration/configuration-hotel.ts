import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { Chambre, Prestation, ReglagesHotel, Saison, TypeChambre, libelleEtat } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { Modale } from '../../../shared/modale';

type Onglet = 'types' | 'chambres' | 'saisons' | 'prestations' | 'reglages';
type Edition =
  | { genre: 'type'; id: number | null; v: Partial<TypeChambre> }
  | { genre: 'chambre'; id: number | null; v: Partial<Chambre> }
  | { genre: 'saison'; id: number | null; v: Partial<Saison> }
  | { genre: 'prestation'; id: number | null; v: Partial<Prestation> };

/** Chambres et tarifs (types et prix, chambres, saisons, prestations) et reglages : une entree de menu par partie, choisie par la route. */
@Component({
  selector: 'app-configuration-hotel',
  imports: [FormsModule, RouterLink, DecimalPipe, DatePipe, Modale, ChampMontant],
  templateUrl: './configuration-hotel.html',
  styleUrls: ['../../pdv/reglages/reglages-blocs.scss', '../_hotel.scss']
})
export class ConfigurationHotel implements OnInit {
  private readonly service = inject(HotelService);
  /** Le client commande au restaurant depuis sa chambre : seulement si l'hotel en tient un. */
  readonly codesQr = inject(AuthService).estRestauration();
  readonly libelleEtat = libelleEtat;
  readonly onglet = signal<Onglet>(inject(ActivatedRoute).snapshot.data['onglet'] ?? 'types');
  readonly types = signal<TypeChambre[]>([]);
  readonly chambres = signal<Chambre[]>([]);
  readonly saisons = signal<Saison[]>([]);
  readonly prestations = signal<Prestation[]>([]);
  readonly reglages = signal<ReglagesHotel | null>(null);
  readonly edition = signal<Edition | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly typesActifs = computed(() => this.types().filter((t) => t.actif));
  readonly lienPublic = computed(() => {
    const c = this.reglages()?.codePublic;
    return c ? `${location.origin}/hotel-en-ligne/${c}` : null;
  });
  r: ReglagesHotel | null = null;

  readonly entetes: Record<Onglet, { titre: string; aide: string }> = {
    types: { titre: 'Types et prix', aide: 'Types de chambre, capacité, prix de la nuit et du week-end.' },
    chambres: { titre: 'Chambres', aide: 'Les chambres de l\'hôtel, leur type et leur étage.' },
    saisons: { titre: 'Saisons', aide: 'Prix particuliers sur une période : fêtes, haute saison...' },
    prestations: { titre: 'Prestations', aide: 'Services facturables ajoutés à la note : petit-déjeuner, blanchisserie, navette...' },
    reglages: { titre: 'Réglages de l\'hôtel', aide: 'Paiement des services, séjour, taxe et réservation en ligne.' }
  };

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.service.types().subscribe((l) => this.types.set(l));
    this.service.chambres().subscribe((l) => this.chambres.set(l));
    this.service.saisons().subscribe((l) => this.saisons.set(l));
    this.service.prestations().subscribe((l) => this.prestations.set(l));
    this.service.reglages().subscribe((g) => { this.reglages.set(g); this.r = { ...g, heureArrivee: g.heureArrivee.slice(0, 5), heureDepart: g.heureDepart.slice(0, 5) }; });
  }

  nouveau(genre: Edition['genre']): void {
    this.erreur.set(null);
    const t = this.typesActifs()[0]?.id ?? null;
    const e: Edition = genre === 'type' ? { genre, id: null, v: { nom: '', capacite: 2, prixNuit: undefined, actif: true } }
      : genre === 'chambre' ? { genre, id: null, v: { numero: '', typeId: t ?? undefined, etage: '', actif: true } }
      : genre === 'saison' ? { genre, id: null, v: { nom: '', debut: '', fin: '', typeId: null } }
      : { genre, id: null, v: { nom: '', actif: true } };
    this.edition.set(e);
  }

  modifier(genre: Edition['genre'], x: TypeChambre | Chambre | Saison | Prestation): void {
    this.erreur.set(null);
    this.edition.set({ genre, id: x.id, v: { ...x } } as Edition);
  }

  enregistrer(): void {
    const e = this.edition();
    if (!e) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    const obs = e.genre === 'type' ? this.service.enregistrerType(e.id, e.v)
      : e.genre === 'chambre' ? this.service.enregistrerChambre(e.id, e.v)
      : e.genre === 'saison' ? this.service.enregistrerSaison(e.id, e.v)
      : this.service.enregistrerPrestation(e.id, e.v);
    (obs as import('rxjs').Observable<unknown>).subscribe({
      next: () => { this.enCours.set(false); this.edition.set(null); this.charger(); },
      error: (x) => { this.enCours.set(false); this.erreur.set(x?.error?.message ?? 'Enregistrement impossible.'); }
    });
  }

  supprimer(): void {
    const e = this.edition();
    if (!e?.id || (e.genre !== 'type' && e.genre !== 'saison') || !window.confirm('Supprimer définitivement ?')) {
      return;
    }
    (e.genre === 'type' ? this.service.supprimerType(e.id) : this.service.supprimerSaison(e.id)).subscribe({
      next: () => { this.edition.set(null); this.charger(); },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Suppression impossible.')
    });
  }

  enregistrerReglages(): void {
    if (!this.r) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    this.service.modifierReglages(this.r).subscribe({
      next: (g) => {
        this.enCours.set(false);
        this.reglages.set(g);
        this.r = { ...g, heureArrivee: g.heureArrivee.slice(0, 5), heureDepart: g.heureDepart.slice(0, 5) };
        this.succes.set('Réglages enregistrés.');
      },
      error: (x) => { this.enCours.set(false); this.erreur.set(x?.error?.message ?? 'Enregistrement impossible.'); }
    });
  }

  copierLien(): void {
    const l = this.lienPublic();
    if (l) {
      navigator.clipboard?.writeText(l).then(() => this.succes.set('Lien copié.'));
    }
  }

  titreEdition(e: Edition): string {
    const t = { type: ['Nouveau type de chambre', 'Modifier le type'], chambre: ['Nouvelle chambre', 'Modifier la chambre'],
      saison: ['Nouvelle saison', 'Modifier la saison'], prestation: ['Nouvelle prestation', 'Modifier la prestation'] }[e.genre];
    return t[e.id ? 1 : 0];
  }
}
