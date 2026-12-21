/** Paie et RH : personnel, avances, bulletins et reglages. */

export type TypeContrat = 'CDI' | 'CDD' | 'STAGE' | 'JOURNALIER' | 'PRESTATAIRE';
export type ModePaiementSalaire = 'ESPECES' | 'VIREMENT' | 'MOBILE_MONEY' | 'CHEQUE';
export type StatutBulletin = 'BROUILLON' | 'VALIDE' | 'PAYE';
export type NatureLigne = 'GAIN' | 'DEDUCTION' | 'COTISATION' | 'IMPOT' | 'RETENUE';
export type OrigineLigne = 'BASE' | 'FIXE' | 'SAISIE' | 'PRESENCE' | 'AVANCE' | 'CALCUL';

export const CONTRATS: { code: TypeContrat; libelle: string }[] = [
  { code: 'CDI', libelle: 'CDI' },
  { code: 'CDD', libelle: 'CDD' },
  { code: 'STAGE', libelle: 'Stage' },
  { code: 'JOURNALIER', libelle: 'Journalier' },
  { code: 'PRESTATAIRE', libelle: 'Prestataire' }
];

export const MODES_SALAIRE: { code: ModePaiementSalaire; libelle: string }[] = [
  { code: 'ESPECES', libelle: 'Especes' },
  { code: 'VIREMENT', libelle: 'Virement' },
  { code: 'MOBILE_MONEY', libelle: 'Mobile money' },
  { code: 'CHEQUE', libelle: 'Cheque' }
];

export const STATUTS_BULLETIN: Record<StatutBulletin, string> = { BROUILLON: 'Brouillon', VALIDE: 'Valide', PAYE: 'Paye' };

export interface ElementFixe {
  id?: number;
  libelle: string;
  montant: number;
  imposable: boolean;
  cotisable: boolean;
}

export interface EmployePaie {
  id: number;
  matricule: string;
  nom: string;
  prenom?: string;
  nomComplet: string;
  telephone?: string;
  email?: string;
  fonction?: string;
  service?: string;
  typeContrat: TypeContrat;
  dateEmbauche?: string;
  dateSortie?: string;
  numeroCnss?: string;
  salaireBase: number;
  personnesACharge: number;
  soumisCotisations: boolean;
  soumisIrpp: boolean;
  modePaiement: ModePaiementSalaire;
  coordonneesPaiement?: string;
  employePresenceId?: number;
  utilisateurId?: number;
  utilisateurEmail?: string;
  actif: boolean;
  elements: ElementFixe[];
  brutMensuel: number;
}

export type EmployePaieRequete = Omit<EmployePaie, 'id' | 'matricule' | 'nomComplet' | 'utilisateurEmail' | 'brutMensuel'
  | 'employePresenceId' | 'utilisateurId' | 'dateEmbauche' | 'dateSortie'> & {
  employePresenceId: number | null;
  utilisateurId: number | null;
  dateEmbauche: string | null;
  dateSortie: string | null;
};

export interface FichePresenceLibre {
  id: number;
  matricule: string;
  nomComplet: string;
  fonction?: string;
}

export interface ComptePaie {
  id: number;
  nomComplet: string;
  email: string;
}

export interface AvancePaie {
  id: number;
  employeId: number;
  employe: string;
  dateAvance: string;
  montant: number;
  moisRetenue: string;
  motif?: string;
  /** Deja prise sur un bulletin valide : elle ne se supprime plus. */
  retenue: boolean;
}

export interface LigneBulletin {
  id?: number;
  nature: NatureLigne;
  origine: OrigineLigne;
  libelle: string;
  base?: number;
  taux?: number;
  montant: number;
  montantEmployeur?: number;
  imposable: boolean;
  cotisable: boolean;
}

export interface Bulletin {
  id: number;
  employeId: number;
  mois: string;
  nom: string;
  matricule: string;
  fonction?: string;
  numeroCnss?: string;
  salaireBase: number;
  personnesACharge: number;
  joursAbsence: number;
  minutesRetard: number;
  brut: number;
  cotisationsSalariales: number;
  cotisationsPatronales: number;
  baseImposable: number;
  irpp: number;
  retenues: number;
  netAPayer: number;
  statut: StatutBulletin;
  valideLe?: string;
  payeLe?: string;
  modePaiement?: ModePaiementSalaire;
  referencePaiement?: string;
  modePrevu: ModePaiementSalaire;
  coordonneesPaiement?: string;
  lignes: LigneBulletin[];
}

export interface MoisPaie {
  mois: string;
  bulletins: Bulletin[];
  /** Employes actifs du mois sans bulletin. */
  sansBulletin: number;
}

export interface ReglagesPaie {
  joursParMois: number;
  heuresParJour: number;
  abattementTaux: number;
  abattementPlafond: number | null;
  deductionParCharge: number;
  chargesMax: number;
  retenuePresence: boolean;
  cotisations: { libelle: string; tauxSalarie: number; tauxEmployeur: number; plafond: number | null }[];
  tranches: { seuil: number; taux: number }[];
}

/** « 2026-12 » → « décembre 2026 ». */
export function libelleMois(mois: string): string {
  const [a, m] = mois.split('-').map(Number);
  return new Date(a, m - 1, 1).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
}
