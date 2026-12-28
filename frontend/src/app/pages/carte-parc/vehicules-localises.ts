import { Injectable, computed, signal } from '@angular/core';
import { AlerteGps, COULEURS_STATUT, MarqueurCarte, ZoneGeofence } from '../../core/models/gps';
import { StatutCamion } from '../../core/models/models';

/** Limite de vitesse du parc : la jauge est pleine a cette valeur. */
export const VITESSE_LIMITE = 90;

/** Couleur de l'itineraire et des camions en mouvement. */
export const ORANGE = '#f0a202';

/** Les vehicules localises, celui qui est suivi, et les chiffres du parc. */
@Injectable()
export class VehiculesLocalises {
  readonly marqueurs = signal<MarqueurCarte[]>([]);
  readonly zones = signal<ZoneGeofence[]>([]);
  readonly alertes = signal<AlerteGps[]>([]);
  readonly camionSuivi = signal<MarqueurCarte | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly derniereMaj = signal<Date | null>(null);

  /** Camion presente dans la fiche du bas : celui suivi, sinon le premier en mouvement. */
  readonly selection = computed(() => {
    const suivi = this.camionSuivi();
    const liste = this.marqueurs();
    return (suivi && liste.find((m) => m.camionId === suivi.camionId))
      ?? liste.find((m) => this.enMouvement(m))
      ?? liste[0]
      ?? null;
  });

  readonly nombreEnMouvement = computed(() => this.marqueurs().filter((m) => this.enMouvement(m)).length);

  /** Vitesse de chaque camion, pour l'histogramme de la tuile « Camions localises ». */
  readonly barresVitesse = computed(() =>
    this.marqueurs().map((m) => ({
      immatriculation: m.immatriculation,
      hauteur: Math.max(8, Math.min(100, ((m.vitesseKmh ?? 0) / VITESSE_LIMITE) * 100)),
      active: this.enMouvement(m)
    }))
  );

  /** Part de chaque etat dans le parc localise, pour la tuile du bas a droite. */
  readonly repartition = computed(() => {
    const liste = this.marqueurs();
    const total = liste.length || 1;
    const compter = (filtre: (m: MarqueurCarte) => boolean) => liste.filter(filtre).length;
    const enLigne = (statuts: StatutCamion[]) => (m: MarqueurCarte) =>
      !m.horsConnexion && statuts.includes(m.statut);
    return [
      { libelle: 'Disponibles', couleur: COULEURS_STATUT.DISPONIBLE, nombre: compter(enLigne(['DISPONIBLE'])) },
      { libelle: 'En mission', couleur: ORANGE, nombre: compter(enLigne(['EN_MISSION', 'EN_LIVRAISON', 'EN_LOCATION'])) },
      { libelle: 'Atelier', couleur: COULEURS_STATUT.EN_MAINTENANCE,
        nombre: compter(enLigne(['EN_MAINTENANCE', 'IMMOBILISE', 'ACCIDENTE', 'HORS_SERVICE', 'VENDU'])) },
      { libelle: 'Hors connexion', couleur: '#8a94a0', nombre: compter((m) => m.horsConnexion) }
    ].map((ligne) => ({ ...ligne, pourcent: Math.round((ligne.nombre / total) * 100) }));
  });

  enMouvement(marqueur: MarqueurCarte): boolean {
    return !marqueur.horsConnexion && (marqueur.vitesseKmh ?? 0) > 0;
  }

  couleurStatut(marqueur: MarqueurCarte): string {
    return marqueur.horsConnexion ? '#8a94a0' : COULEURS_STATUT[marqueur.statut];
  }
}
