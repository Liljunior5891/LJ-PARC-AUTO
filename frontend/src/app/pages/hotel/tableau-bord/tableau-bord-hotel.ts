import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { Component, LOCALE_ID, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Reservation, TableauBordHotel as Tableau } from '../../../core/models/hotel';
import { HotelService } from '../../../core/services/hotel.service';
import { grosMontant } from '../../../shared/montant';
import { PERIODES, Periode, datesDePeriode } from '../../../shared/periodes';
import { FicheSejour } from '../fiche-sejour';
import { FormulaireReservation } from '../formulaire-reservation';

const LARGEUR_COURBES = 820;
const HAUTEUR_COURBES = 260;
const MARGE_GAUCHE = 44;

/**
 * Tableau de bord de l'hotel, sur le modele de ceux du parc et du point de vente :
 * en tete l'hebergement, l'occupation et l'encaisse ; puis l'etat des chambres,
 * les arrivees et departs du jour, la repartition par type, l'evolution et l'occupation par nuit.
 */
@Component({
  selector: 'app-tableau-bord-hotel',
  imports: [DecimalPipe, DatePipe, FormsModule, RouterLink, NgTemplateOutlet, FicheSejour, FormulaireReservation],
  templateUrl: './tableau-bord-hotel.html',
  styleUrls: ['../../tableau-bord/tableau-bord.scss', '../../pdv/tableau-bord/tableau-bord-pdv.scss', './tableau-bord-hotel.scss']
})
export class TableauBordHotel implements OnInit {
  private readonly service = inject(HotelService);
  private readonly locale = inject(LOCALE_ID);

  readonly portees = PERIODES;
  readonly portee = signal<Periode>('CE_MOIS');
  readonly dateDebut = signal(datesDePeriode('CE_MOIS').du);
  readonly dateFin = signal(datesDePeriode('CE_MOIS').au);
  readonly datesValides = computed(() => !!this.dateDebut() && !!this.dateFin() && this.dateDebut() <= this.dateFin());
  readonly donnees = signal<Tableau | null>(null);
  readonly chargement = signal(true);
  readonly erreur = signal<string | null>(null);
  readonly ficheId = signal<number | null>(null);
  readonly nouvelle = signal(false);
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  readonly largeurCourbes = LARGEUR_COURBES;
  readonly hauteurCourbes = HAUTEUR_COURBES;
  readonly couleurNuits = '#22a27a';
  readonly couleurChiffre = '#2f6fd6';

  readonly libellePeriode = computed(() => {
    if (this.portee() === 'PERSONNALISEE') {
      const date = (iso: string) => iso.split('-').reverse().join('/');
      return `du ${date(this.dateDebut())} au ${date(this.dateFin())}`;
    }
    return this.portees.find((p) => p.valeur === this.portee())!.libelle;
  });

  /** Chambres en barre continue, comme l'etat du parc. */
  readonly etats = computed(() => {
    const d = this.donnees();
    if (!d) {
      return [];
    }
    // Une chambre occupee reste « propre » jusqu'au depart : les libres sont le reste.
    const libres = Math.max(0, d.chambres - d.occupees - d.sales - d.horsService);
    return [
      { libelle: 'Occupées', nombre: d.occupees, couleur: '#1f7a5c' },
      { libelle: 'Libres et prêtes', nombre: libres, couleur: '#22c3a6' },
      { libelle: 'À faire', nombre: d.sales, couleur: '#ff8c1a' },
      { libelle: 'Hors service', nombre: d.horsService, couleur: '#d9475b' }
    ];
  });

  readonly maximumTypes = computed(() => Math.max(...(this.donnees()?.parType ?? []).map((t) => t.chiffre), 1));
  readonly maximumNuitsType = computed(() => Math.max(...(this.donnees()?.parType ?? []).map((t) => t.nuits), 1));
  readonly maximumOccupees = computed(() => Math.max(this.donnees()?.chambres ?? 0, 1));
  /** Au plus 31 colonnes lisibles : au-dela, une nuit sur deux ou trois porte son etiquette. */
  readonly pasEtiquettes = computed(() => Math.max(1, Math.ceil((this.donnees()?.parJour.length ?? 0) / 16)));

  /** Hebergement et encaisse par jour, sur un seul axe en FCFA. */
  readonly courbes = computed(() => {
    const serie = this.donnees()?.parJour ?? [];
    const haut = Math.max(...serie.flatMap((p) => [p.hebergement, p.encaisse]), 1);
    const largeurUtile = LARGEUR_COURBES - MARGE_GAUCHE - 16;
    const hauteurUtile = HAUTEUR_COURBES - 30;
    const x = (i: number) => MARGE_GAUCHE + (serie.length < 2 ? largeurUtile / 2 : (i * largeurUtile) / (serie.length - 1));
    const y = (v: number) => 10 + ((haut - v) / haut) * hauteurUtile;
    const trace = (cle: 'hebergement' | 'encaisse', couleur: string, libelle: string) => ({
      libelle, couleur,
      points: serie.map((p, i) => ({ x: x(i), y: y(p[cle]), valeur: p[cle], periode: p.date.slice(8, 10) + '/' + p.date.slice(5, 7) }))
    });
    const pas = Math.max(1, Math.ceil(serie.length / 12));
    return {
      series: [trace('hebergement', this.couleurNuits, 'Hébergement de la nuit'), trace('encaisse', this.couleurChiffre, 'Encaissé')],
      graduations: [0, 1, 2, 3, 4].map((n) => ({ valeur: haut - (haut * n) / 4, y: y(haut - (haut * n) / 4) })),
      etiquettes: serie.map((p, i) => ({ libelle: p.date.slice(8, 10) + '/' + p.date.slice(5, 7), x: x(i) })).filter((_, i) => i % pas === 0),
      zero: y(0)
    };
  });

  ngOnInit(): void {
    this.charger();
  }

  changerPortee(portee: Periode): void {
    if (this.portee() === portee) {
      return;
    }
    if (portee === 'PERSONNALISEE') {
      const { du, au } = datesDePeriode(this.portee());
      this.dateDebut.set(du);
      this.dateFin.set(au);
    }
    this.portee.set(portee);
    this.charger();
  }

  changerDate(borne: 'debut' | 'fin', valeur: string): void {
    (borne === 'debut' ? this.dateDebut : this.dateFin).set(valeur);
    if (this.datesValides()) {
      this.charger();
    }
  }

  charger(): void {
    if (this.portee() === 'PERSONNALISEE' && !this.datesValides()) {
      return;
    }
    this.chargement.set(!this.donnees());
    const { du, au } = this.portee() === 'PERSONNALISEE' ? { du: this.dateDebut(), au: this.dateFin() } : datesDePeriode(this.portee());
    this.service.tableauBord(du, au).subscribe({
      next: (d) => { this.donnees.set(d); this.chargement.set(false); this.erreur.set(null); },
      error: (e) => { this.chargement.set(false); this.erreur.set(e?.error?.message ?? "Impossible de charger les indicateurs de l'hôtel."); }
    });
  }

  ouvrir(r: Reservation): void {
    this.ficheId.set(r.id);
  }

  creee(r: Reservation): void {
    this.nouvelle.set(false);
    this.ficheId.set(r.id);
    this.charger();
  }

  grosMontant(valeur: number): string {
    return grosMontant(valeur, this.locale);
  }

  part(valeur: number, maximum: number): number {
    return valeur <= 0 || maximum <= 0 ? 0 : Math.max(1, Math.round((valeur / maximum) * 100));
  }

  abrege(valeur: number): string {
    const a = Math.abs(valeur);
    return a >= 1_000_000 ? `${(valeur / 1_000_000).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} M`
      : a >= 1000 ? `${Math.round(valeur / 1000)} k` : String(Math.round(valeur));
  }

  initiales(nom?: string): string {
    return (nom ?? '?').split(/\s+/).filter(Boolean).slice(0, 2).map((m) => m[0].toUpperCase()).join('');
  }

  points(serie: { points: { x: number; y: number }[] }): string {
    return serie.points.map((p) => `${p.x},${p.y}`).join(' ');
  }
}
