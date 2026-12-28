import { DatePipe, DecimalPipe } from '@angular/common';
import { AfterViewInit, Component, OnDestroy, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { AlerteGps, MarqueurCarte } from '../../core/models/gps';
import { GpsService } from '../../core/services/gps.service';
import { DessinVehicule } from '../../shared/dessin-vehicule';
import { DessinParc } from './dessin-parc';
import { FondDeCarte } from './fond-de-carte';
import { HorairesParc } from './horaires-parc';
import { JetonsTraceurs } from './jetons-traceurs';
import { PositionsParc } from './positions-parc';
import { TrajetDuJour } from './trajet-du-jour';
import { VITESSE_LIMITE, VehiculesLocalises } from './vehicules-localises';

/** Cadence de rafraichissement des positions sans le temps reel. */
const PERIODE_RAFRAICHISSEMENT_MS = 20_000;

/** Avec le temps reel, rechargement complet (statuts, chauffeurs, hors connexion) moins frequent. */
const PERIODE_EN_DIRECT_MS = 120_000;

/** Delai sans trame au-dela duquel le serveur declare le traceur hors connexion. */
const SEUIL_DECONNEXION_MIN = 120;

@Component({
  selector: 'app-carte-parc',
  imports: [FormsModule, DecimalPipe, DatePipe, DessinVehicule],
  providers: [DessinParc, FondDeCarte, HorairesParc, JetonsTraceurs, PositionsParc, TrajetDuJour, VehiculesLocalises],
  templateUrl: './carte-parc.html',
  styleUrl: './carte-parc.scss'
})
export class CarteParc implements AfterViewInit, OnDestroy {
  private readonly service = inject(GpsService);
  readonly estAdmin = inject(AuthService).aRole('ADMIN');
  readonly dessin = inject(DessinParc);
  private readonly fond = inject(FondDeCarte);
  readonly plages = inject(HorairesParc);
  readonly jetons = inject(JetonsTraceurs);
  readonly positions = inject(PositionsParc);
  readonly itineraire = inject(TrajetDuJour);
  readonly parc = inject(VehiculesLocalises);

  readonly panneauJeton = signal(false);

  ouvrirJeton(): void {
    this.jetons.nouveauJeton.set(null);
    this.jetons.nouveauJetonTraceur.set(null);
    this.jetons.erreurJeton.set(null);
    this.panneauJeton.set(true);
    this.service.etatJeton().subscribe({ next: (e) => this.jetons.etatJeton.set(e) });
    this.jetons.chargerTraceurs();
    this.plages.messageHoraires.set(null);
    this.service.horaires().subscribe({ next: (h) => this.plages.horaires.set({ ...h }) });
  }

  readonly alertesOuvertes = signal(false);
  readonly limiteVitesse = VITESSE_LIMITE;
  private minuterie?: ReturnType<typeof setInterval>;

  ngAfterViewInit(): void {
    this.fond.initialiserCarte();
    this.positions.charger();
    this.minuterie = setInterval(() => {
      // En direct, les positions arrivent seules : le rechargement complet s'espace.
      const periode = this.positions.enDirect() ? PERIODE_EN_DIRECT_MS : PERIODE_RAFRAICHISSEMENT_MS;
      if (Date.now() - this.positions.dernierChargement >= periode - 1000) {
        this.positions.charger();
      }
    }, PERIODE_RAFRAICHISSEMENT_MS);
    this.positions.brancherTempsReel();
  }

  ngOnDestroy(): void {
    if (this.minuterie) {
      clearInterval(this.minuterie);
    }
    clearTimeout(this.positions.redessin);
    this.positions.desabonnements.forEach((d) => d());
    this.fond.observateurTaille?.disconnect();
    this.fond.carte?.remove();
  }

  /** Minutes ecoulees depuis la derniere trame. */
  minutesDepuis(marqueur: MarqueurCarte): number {
    return Math.max(0, Math.round((Date.now() - new Date(marqueur.derniereCommunication).getTime()) / 60000));
  }

  /** Fraicheur du signal : pleine a la reception, vide au seuil de deconnexion. */
  fraicheur(marqueur: MarqueurCarte): number {
    return Math.max(0, 1 - this.minutesDepuis(marqueur) / SEUIL_DECONNEXION_MIN);
  }

  /** Arc de jauge en demi-cercle, rempli selon une part comprise entre 0 et 1. */
  arc(part: number): string {
    const longueur = Math.PI * 50;
    return `${Math.min(Math.max(part, 0), 1) * longueur} ${longueur}`;
  }

  classeGravite(alerte: AlerteGps): string {
    return alerte.gravite === 'CRITIQUE' ? 'gravite critique'
      : alerte.gravite === 'AVERTISSEMENT' ? 'gravite avertissement' : 'gravite';
  }
}
