import { Injectable } from '@angular/core';
import * as L from 'leaflet';

/** Vue par defaut : Lome, siege de l'exploitation. */
const CENTRE_PAR_DEFAUT: L.LatLngExpression = [6.1319, 1.2228];

const ZOOM_PAR_DEFAUT = 8;

/** La carte Leaflet : son fond, ses couches et la zone laissee libre par les tuiles. */
@Injectable()
export class FondDeCarte {
  carte?: L.Map;
  coucheMarqueurs?: L.LayerGroup;
  coucheZones?: L.LayerGroup;
  coucheTrajet?: L.LayerGroup;
  observateurTaille?: ResizeObserver;

  initialiserCarte(): void {
    this.carte = L.map('carte-parc', {
      center: CENTRE_PAR_DEFAUT,
      zoom: ZOOM_PAR_DEFAUT,
      zoomControl: false
    });
    L.control.zoom({ position: 'topright' }).addTo(this.carte);

    // Fond OpenStreetMap, desature par la feuille de style (.fond-clair) :
    // les camions et l'itineraire ressortent sur un plan gris clair.
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      className: 'fond-clair',
      attribution: '© OpenStreetMap'
    }).addTo(this.carte);

    this.coucheZones = L.layerGroup().addTo(this.carte);
    this.coucheTrajet = L.layerGroup().addTo(this.carte);
    this.coucheMarqueurs = L.layerGroup().addTo(this.carte);

    // Leaflet fige ses dimensions a l'initialisation : si le conteneur n'a pas
    // encore sa taille finale (navigation interne, onglet restaure, panneau
    // replie), la carte reste tronquee tant qu'on ne la recalcule pas.
    const conteneur = document.getElementById('carte-parc');
    if (conteneur) {
      this.observateurTaille = new ResizeObserver(() => this.carte?.invalidateSize());
      this.observateurTaille.observe(conteneur);
    }
    setTimeout(() => this.carte?.invalidateSize(), 0);
  }

  /**
   * Zone utile de la carte : la barre d'outils couvre le haut et, sur grand
   * ecran, les tuiles couvrent le bas. Sur petit ecran, elles passent dessous.
   */
  marges(): { paddingTopLeft: L.PointTuple; paddingBottomRight: L.PointTuple } {
    const tuilesSuperposees = !window.matchMedia('(max-width: 1100px)').matches;
    return {
      paddingTopLeft: [40, 90],
      paddingBottomRight: [40, tuilesSuperposees ? 300 : 30]
    };
  }
}
