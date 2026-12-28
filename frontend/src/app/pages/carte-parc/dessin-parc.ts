import { Injectable, inject, signal } from '@angular/core';
import * as L from 'leaflet';
import { MarqueurCarte, ZoneGeofence } from '../../core/models/gps';
import { pictoVehicule } from '../../shared/picto-vehicule';
import { FondDeCarte } from './fond-de-carte';
import { TrajetDuJour } from './trajet-du-jour';
import { VITESSE_LIMITE, VehiculesLocalises } from './vehicules-localises';

/** Les vehicules et les zones dessines sur la carte, et le vehicule mis en avant. */
@Injectable()
export class DessinParc {
  private readonly fond = inject(FondDeCarte);
  private readonly itineraire = inject(TrajetDuJour);
  private readonly parc = inject(VehiculesLocalises);

  readonly afficherZones = signal(true);

  /** La carte ne se cale sur le parc qu'au premier chargement, pas a chaque rafraichissement. */
  private dejaCadree = false;

  dessinerMarqueurs(marqueurs: MarqueurCarte[]): void {
    this.fond.coucheMarqueurs?.clearLayers();
    const choisi = this.parc.selection();
    marqueurs.forEach((marqueur) => {
      const classes = ['pion-camion'];
      if (this.parc.enMouvement(marqueur)) {
        classes.push('en-mouvement');
      }
      if (marqueur.horsConnexion) {
        classes.push('hors-connexion');
      }
      if (choisi?.camionId === marqueur.camionId) {
        classes.push('choisi');
      }
      const icone = L.divIcon({
        className: 'marqueur-parc',
        html: `<span class="${classes.join(' ')}" style="--statut:${this.parc.couleurStatut(marqueur)}"
                 title="${this.echapper(marqueur.immatriculation)}">${pictoVehicule(marqueur.typeDessin)}</span>`,
        iconSize: [34, 34],
        iconAnchor: [17, 17],
        popupAnchor: [0, -18]
      });

      const pion = L.marker([marqueur.latitude, marqueur.longitude], { icon: icone })
        .bindPopup(this.contenuPopup(marqueur), {
          className: 'popup-parc',
          closeButton: false,
          maxWidth: 320,
          autoPanPaddingTopLeft: this.fond.marges().paddingTopLeft,
          autoPanPaddingBottomRight: this.fond.marges().paddingBottomRight
        })
        .on('click', () => this.suivre(marqueur, false))
        .addTo(this.fond.coucheMarqueurs!);
      if (choisi?.camionId === marqueur.camionId && this.popupOuverte) {
        pion.openPopup();
      }
    });

    // Au premier chargement, la carte se cale sur l'etendue du parc.
    if (marqueurs.length > 0 && !this.dejaCadree) {
      this.dejaCadree = true;
      this.cadrerParc();
    }
  }

  /** Une popup ouverte reste ouverte d'un rafraichissement a l'autre. */
  private popupOuverte = false;

  cadrerParc(): void {
    const liste = this.parc.marqueurs();
    if (liste.length === 0) {
      return;
    }
    const limites = L.latLngBounds(liste.map((m) => [m.latitude, m.longitude] as L.LatLngTuple));
    this.fond.carte?.fitBounds(limites, { ...this.fond.marges(), maxZoom: 13 });
  }

  /** Fenetre d'information : camion, activite, jauge de vitesse, chauffeur et derniere trame. */
  private contenuPopup(marqueur: MarqueurCarte): string {
    const vitesse = Math.round(marqueur.vitesseKmh ?? 0);
    const part = Math.min(vitesse / VITESSE_LIMITE, 1);
    const circonference = 2 * Math.PI * 15;
    const heure = new Date(marqueur.derniereCommunication)
      .toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    return `
      <div class="entete-popup">
        <span class="picto-popup">${pictoVehicule(marqueur.typeDessin)}</span>
        <div>
          <strong>${this.echapper(marqueur.immatriculation)}</strong>
          <small>${this.echapper(marqueur.activite ?? marqueur.statutLibelle)}</small>
        </div>
        <svg class="anneau-popup" viewBox="0 0 36 36">
          <circle cx="18" cy="18" r="15" class="fond" />
          <circle cx="18" cy="18" r="15" class="valeur"
                  stroke-dasharray="${part * circonference} ${circonference}" transform="rotate(-90 18 18)" />
          <text x="18" y="21">${vitesse}</text>
        </svg>
      </div>
      <div class="ligne-popup"><b>Chauffeur</b> · ${this.echapper(marqueur.chauffeurNom ?? 'sans chauffeur')}</div>
      <div class="ligne-popup"><b>Signal</b> · ${marqueur.horsConnexion ? 'hors connexion depuis' : 'derniere trame a'} ${heure}</div>`;
  }

  dessinerZones(zones: ZoneGeofence[]): void {
    this.fond.coucheZones?.clearLayers();
    if (!this.afficherZones()) {
      return;
    }
    zones.forEach((zone) => {
      L.circle([zone.latitude, zone.longitude], {
        radius: zone.rayonMetres,
        color: zone.couleur,
        fillColor: zone.couleur,
        fillOpacity: 0.12,
        weight: 1.5,
        dashArray: '4 4'
      })
        .bindPopup(`<strong>${this.echapper(zone.nom)}</strong><br>${zone.typeLibelle}<br>Rayon : ${zone.rayonMetres} m`)
        .addTo(this.fond.coucheZones!);
    });
  }

  basculerZones(): void {
    this.afficherZones.update((visible) => !visible);
    this.dessinerZones(this.parc.zones());
  }

  /** Suit un camion : fiche du bas, marqueur mis en avant et, au besoin, carte recentree. */
  suivre(marqueur: MarqueurCarte, centrer = true): void {
    this.parc.camionSuivi.set(marqueur);
    this.popupOuverte = true;
    if (this.itineraire.trajet() && this.itineraire.trajet()!.camionId !== marqueur.camionId) {
      this.itineraire.effacerTrajet();
    }
    this.dessinerMarqueurs(this.parc.marqueurs());
    if (centrer) {
      this.fond.carte?.setView([marqueur.latitude, marqueur.longitude], Math.max(this.fond.carte.getZoom(), 12));
    }
  }

  /** Fleches de la fiche : passe au camion precedent ou suivant. */
  parcourir(pas: number): void {
    const liste = this.parc.marqueurs();
    const courant = this.parc.selection();
    if (liste.length === 0 || !courant) {
      return;
    }
    const index = liste.findIndex((m) => m.camionId === courant.camionId);
    this.suivre(liste[(index + pas + liste.length) % liste.length]);
  }

  private echapper(texte: string): string {
    return texte.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
  }
}
