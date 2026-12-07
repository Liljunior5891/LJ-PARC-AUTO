/** Comptes speciaux des produits finances par des associes (option associes du PDV). */

export interface FinanceurCompte {
  associeId: number;
  nom: string;
  tauxFinancement: number;
}

export interface SituationCompte {
  apports: number;
  coutVentes: number;
  stockRepris: number;
  stockRendu: number;
  /** Marchandise entree en stock (receptions, entrees), au cout. */
  achats: number;
  /** Pertes, casse et manques d'inventaire moins les surplus : rembourses par la marge. */
  pertes: number;
  /** Retraits verses aux financeurs, pris sur le solde. */
  retraits: number;
  /** Argent disponible pour racheter ; negatif = avance de l'entreprise. */
  solde: number;
  valeurStock: number;
  /** Solde + stock au cout d'achat. */
  capital: number;
  /** Commandes fournisseurs passees, pas encore recues. */
  commandesEnCours: number;
  soldeApresCommandes: number;
}

export interface ResumeCompte {
  id: number;
  nom: string;
  note?: string | null;
  ouvertLe: string;
  actif: boolean;
  financeurs: FinanceurCompte[];
  produits: number;
  categories: number;
  situation: SituationCompte;
}

export interface PerimetreCompte {
  id: number;
  articleId?: number | null;
  articleNom?: string | null;
  categorieId?: number | null;
  categorieNom?: string | null;
  ajouteLe: string;
  retireLe?: string | null;
}

export interface PartFinanceur {
  /** Nul pour l'entreprise. */
  associeId?: number | null;
  nom: string;
  tauxFinancement: number;
  apporte: number;
  attendu: number;
  /** Positif : a avance plus que sa part ; negatif : reste a apporter. */
  ecart: number;
  partCapital: number;
  /** Ce qui lui revient : part du capital + ecart. Limite de ses retraits, verse a son depart. */
  avoir: number;
}

export type TypeRetrait = 'RETRAIT' | 'DEPART';
export type StatutRetrait = 'DEMANDE' | 'VALIDE' | 'REFUSE' | 'ANNULE';
export type SourceVersement = 'BANQUE' | 'COFFRE';

export const LIBELLES_STATUT_RETRAIT: Record<StatutRetrait, string> = {
  DEMANDE: 'A valider',
  VALIDE: 'Verse',
  REFUSE: 'Refuse',
  ANNULE: 'Annule'
};

export interface RetraitCompte {
  id: number;
  numero: string;
  compteId: number;
  compteNom: string;
  type: TypeRetrait;
  typeLibelle: string;
  associeId: number;
  associeNom: string;
  montantDemande?: number | null;
  montant?: number | null;
  montantCompte?: number | null;
  montantRachat?: number | null;
  motif?: string | null;
  statut: StatutRetrait;
  demandeParNom: string;
  demandeLe: string;
  source?: SourceVersement | null;
  coffreNom?: string | null;
  banque?: string | null;
  reference?: string | null;
  dateVersement?: string | null;
  traiteParNom?: string | null;
  traiteLe?: string | null;
  motifRefus?: string | null;
  annuleLe?: string | null;
  annuleParNom?: string | null;
  motifAnnulation?: string | null;
}

/** Ce que l'assistant montre avant la creation. */
export interface ApercuCompte {
  nomPropose: string;
  produits: number;
  valeurStock: number;
}

export interface FinanceurAssistant {
  associeId: number;
  tauxFinancement: number;
  tauxMarge: number | null;
}

export interface FormulaireVersement {
  circuitActif: boolean;
  coffres: ChoixCompte[];
}

export interface MouvementCompte {
  date: string;
  type: string;
  libelle: string;
  reference?: string | null;
  financeur?: string | null;
  credit: number;
  debit: number;
  solde: number;
  ecritureId?: number | null;
  annule: boolean;
}

export interface DetailCompte {
  compte: ResumeCompte;
  perimetre: PerimetreCompte[];
  historique: PerimetreCompte[];
  parts: PartFinanceur[];
  releve: MouvementCompte[];
  retraits: RetraitCompte[];
}

export interface ChoixCompte {
  id: number;
  libelle: string;
}

export interface FormulaireCompte {
  associes: ChoixCompte[];
  articles: ChoixCompte[];
  categories: ChoixCompte[];
}

export type TypeEcritureManuelle = 'OUVERTURE' | 'AFFECTATION';

export const LIBELLES_MOUVEMENT: Partial<Record<string, string>> = {
  APPORT: 'Apport',
  OUVERTURE: "Capital d'ouverture",
  AFFECTATION: 'Affectation',
  STOCK_REPRIS: 'Stock repris',
  STOCK_RENDU: 'Stock rendu',
  VENTES: 'Ventes',
  REGLEMENT: 'Reglement',
  ACHAT: 'Achat',
  SURPLUS: 'Surplus',
  PERTE: 'Perte',
  RETRAIT: 'Retrait',
  DEPART: 'Depart',
  RACHAT: 'Rachat'
};

/** Un produit du compte sur la periode, vu par son financeur. */
export interface ProduitFinance {
  articleId: number;
  nom: string;
  categorie?: string | null;
  unite?: string | null;
  stock: number;
  valeurStock: number;
  quantiteVendue: number;
  ventes: number;
  coutVentes: number;
  marge: number;
  pertes: number;
}

export interface CommandeEnCoursCompte {
  numero: string;
  article: string;
  resteARecevoir: number;
}

/** Un compte vu par l'un de ses financeurs (espace associe). */
export interface MonCompteFinance {
  compte: ResumeCompte;
  perimetre: PerimetreCompte[];
  maPart: PartFinanceur;
  maximumRetrait: number;
  produits: ProduitFinance[];
  commandes: CommandeEnCoursCompte[];
  releve: MouvementCompte[];
  mesRetraits: RetraitCompte[];
  demandeEnAttente: boolean;
}
