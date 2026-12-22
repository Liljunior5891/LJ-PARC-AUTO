import { Chambre, Reservation } from '../../../core/models/hotel';

export type Situation = 'LIBRE' | 'ARRIVEE' | 'RESERVEE' | 'OCCUPEE' | 'DEPART' | 'MENAGE' | 'PANNE';

export interface PorteChambre {
  chambre: Chambre;
  situation: Situation;
  /** Reservation qui tient la chambre ce jour-la. */
  reservation: Reservation | null;
  /** Prochain client attendu apres elle (ou apres une chambre libre). */
  suivante: Reservation | null;
}

export interface Etage {
  libelle: string;
  portes: PorteChambre[];
}

/** Ce que montre la porte d'une chambre un jour donne ; menage et depart en retard ne comptent qu'aujourd'hui. */
export function situer(chambre: Chambre, reservations: Reservation[], jour: string, aujourdhui: string): PorteChambre {
  const ceJour = jour === aujourdhui;
  const siennes = reservations.filter((r) => r.chambreId === chambre.id).sort((a, b) => a.arrivee.localeCompare(b.arrivee));
  const sejour = siennes.find((r) => r.statut === 'EN_COURS' && r.arrivee <= jour && (ceJour || r.depart >= jour)) ?? null;
  const attendues = siennes.filter((r) => (r.statut === 'CONFIRMEE' || r.statut === 'EN_ATTENTE_PAIEMENT') && r.depart > jour);
  const attendue = attendues.find((r) => r.arrivee <= jour) ?? null;
  const porte = (situation: Situation, reservation: Reservation | null): PorteChambre =>
    ({ chambre, situation, reservation, suivante: attendues.find((r) => r !== reservation) ?? null });

  // Un autre jour, la chambre quittee puis reprise le meme jour appartient au client qui arrive.
  if (sejour && (ceJour || sejour.depart > jour || !attendue)) {
    return porte(sejour.depart <= jour ? 'DEPART' : 'OCCUPEE', sejour);
  }
  if (attendue) {
    return porte(ceJour || attendue.arrivee === jour ? 'ARRIVEE' : 'RESERVEE', attendue);
  }
  if (chambre.etat === 'HORS_SERVICE') {
    return porte('PANNE', null);
  }
  return porte(ceJour && chambre.etat !== 'PROPRE' ? 'MENAGE' : 'LIBRE', null);
}

/** Niveau d'un etage saisi librement (« 2 », « 1er », « RDC », « Sous-sol ») ; null si illisible. */
function niveau(etage: string | null | undefined): number | null {
  const e = (etage ?? '').trim().toLowerCase();
  if (/^(rdc|rez)/.test(e)) {
    return 0;
  }
  if (/^sous/.test(e)) {
    return -1;
  }
  const n = e.match(/-?\d+/);
  return n ? Number(n[0]) : null;
}

/** Les etages de bas en haut, puis les lieux nommes (« Terrasse ») et enfin les chambres sans etage. */
export function parEtage(portes: PorteChambre[]): Etage[] {
  const groupes = new Map<string, { rang: number; etage: Etage }>();
  for (const p of portes) {
    const n = niveau(p.chambre.etage);
    const texte = p.chambre.etage?.trim();
    const libelle = n === 0 ? 'Rez-de-chaussée' : n === -1 ? 'Sous-sol' : n !== null ? `Étage ${n}` : texte || 'Autres chambres';
    if (!groupes.has(libelle)) {
      groupes.set(libelle, { rang: n ?? (texte ? 1000 : 1001), etage: { libelle, portes: [] } });
    }
    groupes.get(libelle)!.etage.portes.push(p);
  }
  const numerique = new Intl.Collator('fr', { numeric: true });
  return [...groupes.values()].sort((a, b) => a.rang - b.rang || numerique.compare(a.etage.libelle, b.etage.libelle)).map(({ etage }) => {
    etage.portes.sort((a, b) => numerique.compare(a.chambre.numero, b.chambre.numero));
    return etage;
  });
}
