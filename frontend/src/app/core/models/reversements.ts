/** Ventes en ligne encaissees par Nova puis reversees aux entreprises. */
export interface SoldeReversement {
  disponible: number;
  enAttenteLivraison: number;
  demande: number;
  reverse: number;
  commission: number;
  aRembourser: number;
  /** Scolarite payee en ligne par les parents (module Ecole), comprise dans le disponible. */
  scolarite: number;
  /** Acomptes des reservations d'hotel payees en ligne. */
  hotel: number;
}

export type StatutReversement = 'DEMANDE' | 'PAYE' | 'REFUSE' | 'ANNULEE';
export type MoyenReversement = 'MOBILE_MONEY' | 'VIREMENT';

export interface Reversement {
  id: number;
  entrepriseId: number;
  entreprise: string;
  montant: number;
  moyen: MoyenReversement;
  coordonnees: string;
  statut: StatutReversement;
  demandeLe: string;
  demandePar?: string;
  traiteLe?: string;
  traitePar?: string;
  reference?: string;
  motif?: string;
}

export interface CommandePayeeEnLigne {
  id: number;
  entrepriseId: number;
  entreprise: string;
  numero: string;
  date: string;
  client: string;
  total: number;
  commission: number;
  net: number;
  statut: string;
  statutPaiement: string;
  reseau?: string;
  referencePaiement?: string;
  rembourseLe?: string;
  referenceRemboursement?: string;
}

export interface VueReversementsEntreprise {
  solde: SoldeReversement;
  tauxCommission: number;
  reversements: Reversement[];
  commandes: CommandePayeeEnLigne[];
}

export interface VueReversementsPlateforme {
  tauxCommission: number;
  soldes: { entrepriseId: number; entreprise: string; solde: SoldeReversement }[];
  demandes: Reversement[];
  aRembourser: CommandePayeeEnLigne[];
  /** Paiements de trop (double paiement, commande deja reglee en caisse), a rendre au client. */
  paiementsARembourser: { reference: string; entrepriseId: number; entreprise: string; commande: string;
    client: string; montant: number; date: string }[];
  historique: Reversement[];
}

export const LIBELLE_STATUT_REVERSEMENT: Record<StatutReversement, string> = {
  DEMANDE: 'En attente',
  PAYE: 'Paye',
  REFUSE: 'Refuse',
  ANNULEE: 'Annulee'
};

export const LIBELLE_MOYEN_REVERSEMENT: Record<MoyenReversement, string> = {
  MOBILE_MONEY: 'Mobile money',
  VIREMENT: 'Virement bancaire'
};
