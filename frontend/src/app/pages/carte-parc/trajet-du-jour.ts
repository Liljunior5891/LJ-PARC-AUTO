import { Injectable, inject, signal } from '@angular/core';
import * as L from 'leaflet';
import { Trajet } from '../../core/models/gps';
import { GpsService } from '../../core/services/gps.service';
import { FondDeCarte } from './fond-de-carte';
import { ORANGE, VehiculesLocalises } from './vehicules-localises';

/** L'itineraire d'un vehicule pour la journee choisie. */
@Injectable()
export class TrajetDuJour {
  private readonly service = inject(GpsService);
  private readonly fond = inject(FondDeCarte);
  private readonly parc = inject(VehiculesLocalises);

  readonly trajet = signal<Trajet | null>(null);
  dateTrajet = new Date().toISOString().slice(0, 10);

  /** Affiche l'itineraire du camion pour la journee choisie (chapitre 24). */
  afficherTrajet(camionId: number): void {
    const debut = `${this.dateTrajet}T00:00:00Z`;
    const fin = `${this.dateTrajet}T23:59:59Z`;
    this.service.trajet(camionId, debut, fin).subscribe({
      next: (trajet) => {
        this.trajet.set(trajet);
        this.dessinerTrajet(trajet);
      },
      error: () => this.parc.erreur.set('Chargement du trajet impossible.')
    });
  }

  private dessinerTrajet(trajet: Trajet): void {
    this.fond.coucheTrajet?.clearLayers();
    if (trajet.points.length === 0) {
      return;
    }
    const points = trajet.points.map((p) => [p.latitude, p.longitude] as L.LatLngTuple);

    L.polyline(points, { color: ORANGE, weight: 4, opacity: 0.9, lineJoin: 'round' }).addTo(this.fond.coucheTrajet!);
    L.circleMarker(points[0], { radius: 6, color: '#fff', weight: 2, fillColor: '#1d2b26', fillOpacity: 1 })
      .bindPopup('Depart')
      .addTo(this.fond.coucheTrajet!);

    this.fond.carte?.fitBounds(L.latLngBounds(points), this.fond.marges());
  }

  effacerTrajet(): void {
    this.trajet.set(null);
    this.fond.coucheTrajet?.clearLayers();
  }
}
