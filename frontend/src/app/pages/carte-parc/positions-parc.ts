import { Injectable, inject } from '@angular/core';
import { AlerteGps, MarqueurCarte } from '../../core/models/gps';
import { GpsService } from '../../core/services/gps.service';
import { TempsReelService } from '../../core/services/temps-reel.service';
import { DessinParc } from './dessin-parc';
import { VehiculesLocalises } from './vehicules-localises';

/** Positions et alertes : lues au serveur, puis recues en direct. */
@Injectable()
export class PositionsParc {
  private readonly service = inject(GpsService);
  private readonly tempsReel = inject(TempsReelService);
  private readonly dessin = inject(DessinParc);
  private readonly parc = inject(VehiculesLocalises);

  /** Positions recues en direct par la WebSocket. */
  readonly enDirect = this.tempsReel.connecte;

  desabonnements: (() => void)[] = [];
  dernierChargement = 0;
  redessin?: ReturnType<typeof setTimeout>;

  /** Positions et alertes poussees par le serveur des leur enregistrement. */
  brancherTempsReel(): void {
    const positions = this.tempsReel.canal('/gps/positions');
    const alertes = this.tempsReel.canal('/gps/alertes');
    if (!positions || !alertes) {
      return;
    }
    this.desabonnements.push(
      this.tempsReel.abonner(positions, (corps) => this.recevoirPosition(corps)),
      this.tempsReel.abonner(alertes, () =>
        this.service.alertesRecentes(8).subscribe({ next: (a) => this.parc.alertes.set(a) }))
    );
  }

  private recevoirPosition(corps: string): void {
    let p: { camionId: number; latitude: number; longitude: number; vitesseKmh?: number | null;
             direction?: number | null; horodatage: string };
    try {
      p = JSON.parse(corps);
    } catch {
      return;
    }
    const liste = this.parc.marqueurs();
    const actuel = liste.find((m) => m.camionId === p.camionId);
    if (!actuel) {
      // Vehicule pas encore sur la carte : rechargement complet (statut, chauffeur, dessin).
      this.charger();
      return;
    }
    // Une trame rejouee en retard ne fait pas reculer le vehicule.
    if (new Date(p.horodatage).getTime() < new Date(actuel.derniereCommunication).getTime()) {
      return;
    }
    const maj: MarqueurCarte = {
      ...actuel,
      latitude: +p.latitude,
      longitude: +p.longitude,
      vitesseKmh: p.vitesseKmh == null ? undefined : +p.vitesseKmh,
      direction: p.direction ?? undefined,
      derniereCommunication: p.horodatage,
      horsConnexion: false
    };
    this.parc.marqueurs.set(liste.map((m) => (m.camionId === p.camionId ? maj : m)));
    this.parc.derniereMaj.set(new Date());
    // Un lot de positions ne redessine la carte qu'une fois.
    clearTimeout(this.redessin);
    this.redessin = setTimeout(() => this.dessin.dessinerMarqueurs(this.parc.marqueurs()), 250);
  }

  charger(): void {
    this.dernierChargement = Date.now();
    this.service.carte().subscribe({
      next: (marqueurs) => {
        this.parc.marqueurs.set(marqueurs);
        this.dessin.dessinerMarqueurs(marqueurs);
        this.parc.derniereMaj.set(new Date());
        this.parc.erreur.set(null);
      },
      error: () => this.parc.erreur.set('Chargement des positions impossible.')
    });
    this.service.zones().subscribe({
      next: (zones) => {
        this.parc.zones.set(zones);
        this.dessin.dessinerZones(zones);
      }
    });
    this.service.alertesRecentes(8).subscribe({
      next: (alertes) => this.parc.alertes.set(alertes)
    });
  }

  traiter(alerte: AlerteGps): void {
    this.service.traiterAlerte(alerte.id).subscribe({
      next: () => this.service.alertesRecentes(8).subscribe({
        next: (alertes) => this.parc.alertes.set(alertes)
      }),
      error: () => this.parc.erreur.set('Traitement de l alerte impossible.')
    });
  }
}
