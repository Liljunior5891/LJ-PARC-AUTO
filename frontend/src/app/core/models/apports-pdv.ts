/** Apports de fonds des associes au point de vente. */

export type ModeVersementApport = 'ESPECES' | 'VIREMENT' | 'MOBILE_MONEY' | 'CHEQUE';
export type DestinationApport = 'BANQUE' | 'CAISSE' | 'COFFRE';
export type StatutApport = 'VALIDE' | 'ANNULE';

export const MODES_VERSEMENT_APPORT: { valeur: ModeVersementApport; libelle: string }[] = [
  { valeur: 'ESPECES', libelle: 'Especes' },
  { valeur: 'VIREMENT', libelle: 'Virement' },
  { valeur: 'MOBILE_MONEY', libelle: 'Mobile money' },
  { valeur: 'CHEQUE', libelle: 'Cheque' }
];

export interface ApportPdv {
  id: number;
  numero: string;
  associeId?: number | null;
  apporteurNom: string;
  montant: number;
  dateApport: string;
  modeVersement: ModeVersementApport;
  modeLibelle: string;
  reference?: string | null;
  destination: DestinationApport;
  destinationLibelle: string;
  sessionNumero?: string | null;
  caisseNom?: string | null;
  coffreNom?: string | null;
  observations?: string | null;
  piece: boolean;
  pieceNom?: string | null;
  statut: StatutApport;
  auteurNom: string;
  enregistreLe: string;
  annuleLe?: string | null;
  annuleParNom?: string | null;
  motifAnnulation?: string | null;
  /** Compte special des produits finances que l'apport alimente. */
  compteSpecialId?: number | null;
}

export interface ApporteurPdv {
  associeId?: number | null;
  nom: string;
  total: number;
  nombre: number;
  /** Part dans le total des apports de la periode, en %. */
  part: number;
}

export interface SyntheseApports {
  total: number;
  banque: number;
  caisse: number;
  coffre: number;
  apporteurs: ApporteurPdv[];
  apports: ApportPdv[];
}

export interface ChoixApport {
  id: number;
  libelle: string;
}

export interface FormulaireApport {
  associes: ChoixApport[];
  sessions: ChoixApport[];
  coffres: ChoixApport[];
  circuitActif: boolean;
  /** Comptes speciaux des produits finances, avec les associes qui les financent. */
  comptesSpeciaux: { id: number; libelle: string; associes: number[] }[];
}

export interface SaisieApport {
  associeId: number | null;
  apporteurNom: string | null;
  montant: number;
  dateApport: string | null;
  modeVersement: ModeVersementApport;
  reference: string | null;
  destination: DestinationApport;
  sessionId: number | null;
  coffreId: number | null;
  observations: string | null;
  compteSpecialId: number | null;
}
