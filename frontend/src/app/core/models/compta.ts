/** Comptabilite SYSCOHADA : plan, ecritures, etats, TVA, cloture et rapprochement. */

export type Journal = 'VE' | 'AC' | 'CA' | 'BQ' | 'PA' | 'OD';

export const JOURNAUX: { code: Journal; libelle: string }[] = [
  { code: 'VE', libelle: 'Ventes' },
  { code: 'AC', libelle: 'Achats' },
  { code: 'CA', libelle: 'Caisse' },
  { code: 'BQ', libelle: 'Banque et mobile money' },
  { code: 'PA', libelle: 'Paie' },
  { code: 'OD', libelle: 'Operations diverses' }
];

export function libelleJournal(code: string): string {
  return JOURNAUX.find((j) => j.code === code)?.libelle ?? code;
}

export interface ReglagesCompta {
  dateDebut: string;
  assujettiTva: boolean;
  tauxTva: number;
  /** Jour où la nouvelle TVA commence, à l'enregistrement ; aujourd'hui par défaut. */
  tvaDepuis?: string | null;
}

export interface CompteComptable {
  id: number;
  numero: string;
  libelle: string;
  actif: boolean;
}

export interface AffectationCompte {
  cle: string;
  module: string;
  categorie: string;
  compte: string;
}

export interface LigneEcriture {
  id: number;
  compte: string;
  libelleCompte: string | null;
  libelle: string | null;
  debit: number;
  credit: number;
  rapprocheLe: string | null;
}

export interface Ecriture {
  id: number;
  numero: string;
  journal: Journal;
  date: string;
  libelle: string;
  piece: string | null;
  sourceType: string | null;
  automatique: boolean;
  auteur: string | null;
  total: number;
  lignes: LigneEcriture[];
}

export interface EcritureRequete {
  journal: Journal;
  date: string;
  libelle: string;
  piece: string | null;
  lignes: { compte: string; libelle: string | null; debit: number; credit: number }[];
}

export interface MouvementCompte {
  ecritureId: number;
  numero: string;
  journal: Journal;
  date: string;
  libelle: string;
  piece: string | null;
  debit: number;
  credit: number;
  solde: number;
}

export interface CompteDuLivre {
  compte: string;
  libelle: string | null;
  ouverture: number;
  debit: number;
  credit: number;
  cloture: number;
  mouvements: MouvementCompte[];
}

export interface LigneBalance {
  compte: string;
  libelle: string | null;
  ouvertureDebit: number;
  ouvertureCredit: number;
  mouvementDebit: number;
  mouvementCredit: number;
  soldeDebit: number;
  soldeCredit: number;
}

export interface LigneEtat {
  code: string;
  libelle: string;
  montant: number;
  total: boolean;
}

export interface Bilan {
  actif: LigneEtat[];
  passif: LigneEtat[];
  totalActif: number;
  totalPassif: number;
  resultat: number;
}

export interface LigneTva {
  ecritureId: number;
  numero: string;
  date: string;
  libelle: string;
  compte: string;
  montant: number;
}

export interface Tva {
  mois: string;
  collectee: number;
  deductible: number;
  aPayer: number;
  credit: number;
  collectees: LigneTva[];
  deductibles: LigneTva[];
}

export interface MoisCompta {
  mois: string;
  cloture: boolean;
  ecritures: number;
  total: number;
}

export interface MouvementRapprochement {
  id: number;
  numero: string;
  date: string;
  libelle: string;
  debit: number;
  credit: number;
  rapprocheLe: string | null;
}

export interface SoldeCompte {
  compte: string;
  solde: number;
  soldePointe: number;
}

export type EtatCompta = 'journal' | 'grand-livre' | 'balance' | 'resultat' | 'bilan' | 'tva';
