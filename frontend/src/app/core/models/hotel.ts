/** Module Hotellerie. */

export type ModeExtras = 'NOTE_CHAMBRE' | 'SEPARE';
export type EtatChambre = 'PROPRE' | 'SALE' | 'EN_NETTOYAGE' | 'HORS_SERVICE';
export type StatutReservation = 'EN_ATTENTE_PAIEMENT' | 'CONFIRMEE' | 'EN_COURS' | 'TERMINEE' | 'ANNULEE' | 'NO_SHOW';
export type ModePaiementHotel = 'ESPECES' | 'MOBILE_MONEY' | 'CARTE' | 'VIREMENT' | 'CHEQUE';

export interface ReglagesHotel {
  modeExtras: ModeExtras;
  heureArrivee: string;
  heureDepart: string;
  taxeSejour: number;
  reservationEnLigne: boolean;
  acomptePourcent: number;
  paiementArrivee: boolean;
  descriptionPublique: string | null;
  telephonePublic: string | null;
  notifierClients: boolean;
  codePublic?: string | null;
  paiementEnLigne?: boolean;
}

export interface TypeChambre {
  id: number;
  nom: string;
  description?: string | null;
  capacite: number;
  prixNuit: number;
  prixWeekend?: number | null;
  actif: boolean;
  chambres: number;
}

export interface Saison {
  id: number;
  nom: string;
  debut: string;
  fin: string;
  typeId?: number | null;
  typeNom?: string | null;
  prixNuit: number;
}

export interface Chambre {
  id: number;
  numero: string;
  typeId: number;
  typeNom?: string;
  etage?: string | null;
  etat: EtatChambre;
  note?: string | null;
  actif: boolean;
}

export interface Prestation {
  id: number;
  nom: string;
  prix: number;
  actif: boolean;
}

export interface Nuit {
  date: string;
  prix: number;
  tarif: string;
}

export interface TypeDisponible {
  typeId: number;
  nom: string;
  description?: string | null;
  capacite: number;
  nuits: number;
  total: number;
  detail: Nuit[];
  chambres: { id: number; numero: string; etage?: string | null }[];
}

export interface Reservation {
  id: number;
  numero: string;
  chambreId: number;
  chambre: string;
  typeNom: string;
  arrivee: string;
  depart: string;
  nuits: number;
  adultes: number;
  enfants: number;
  clientNom: string;
  telephone?: string | null;
  email?: string | null;
  nationalite?: string | null;
  pieceType?: string | null;
  pieceNumero?: string | null;
  statut: StatutReservation;
  origine: 'RECEPTION' | 'EN_LIGNE';
  note?: string | null;
  arriveLe?: string | null;
  partiLe?: string | null;
  factureNumero?: string | null;
  motifAnnulation?: string | null;
  total: number;
  paye: number;
  solde: number;
  acompteDemande?: number | null;
}

export interface LigneFolio {
  type: 'NUITS' | 'TAXE' | 'EXTRA' | 'VEHICULE' | 'RESTAURANT' | 'REMISE';
  date: string;
  libelle: string;
  quantite: number;
  prixUnitaire: number;
  montant: number;
  extraId?: number | null;
  reference?: string | null;
  annulee?: boolean;
}

export interface Folio {
  nuits: number;
  taxe: number;
  extras: number;
  restaurant: number;
  remise: number;
  total: number;
  paye: number;
  solde: number;
  lignes: LigneFolio[];
}

export interface PaiementHotel {
  id: number;
  numero: string;
  reservationId: number;
  montant: number;
  datePaiement: string;
  mode: ModePaiementHotel;
  reference?: string | null;
  auteur?: string | null;
  statut: 'VALIDE' | 'ANNULE';
  motifAnnulation?: string | null;
}

export interface FicheReservation {
  reservation: Reservation;
  folio: Folio;
  paiements: PaiementHotel[];
}

export interface Encaissement {
  id: number;
  numero: string;
  datePaiement: string;
  montant: number;
  mode: ModePaiementHotel;
  reference?: string | null;
  auteur?: string | null;
  statut: 'VALIDE' | 'ANNULE';
  reservationId: number;
  reservationNumero: string;
  client: string;
  chambre: string;
}

export interface TableauBordHotel {
  chambres: number;
  occupees: number;
  arriveesAttendues: number;
  departsAttendus: number;
  enRetard: number;
  sales: number;
  horsService: number;
  tachesOuvertes: number;
  tauxOccupation: number;
  nuitsVendues: number;
  chiffreHebergement: number;
  prixMoyen: number;
  revpar: number;
  encaisse: number;
  soldesOuverts: number;
  arrivees: Reservation[];
  departs: Reservation[];
  propres: number;
  parJour: { date: string; occupees: number; hebergement: number; encaisse: number }[];
  parType: { type: string; nuits: number; chiffre: number }[];
}

export interface EtatChambreMenage {
  id: number;
  numero: string;
  typeNom: string;
  etage?: string | null;
  etat: EtatChambre;
  note?: string | null;
  occupant?: string | null;
  departPrevu?: string | null;
  prochaineArrivee?: string | null;
  prochainClient?: string | null;
  tachesOuvertes: number;
}

export interface TacheHotel {
  id: number;
  chambreId: number;
  chambre: string;
  type: 'MENAGE' | 'MAINTENANCE';
  description?: string | null;
  statut: 'A_FAIRE' | 'EN_COURS' | 'FAITE';
  assignee?: string | null;
  creeLe?: string;
  creePar?: string | null;
  faiteLe?: string | null;
  faitePar?: string | null;
}

export interface LocationFlotte {
  id: number;
  numero: string;
  immatriculation: string;
  vehicule: string;
  client?: string | null;
  debut?: string | null;
  fin?: string | null;
  typeLocation: string;
  tarif: number;
  montantPropose: number;
}

/** Sejour en cours sur lequel la caisse peut mettre une vente. */
export interface SejourOuvert {
  id: number;
  chambre: string;
  client: string;
  depart: string;
}

export const MODES_HOTEL: { code: ModePaiementHotel; libelle: string }[] = [
  { code: 'ESPECES', libelle: 'Espèces' },
  { code: 'MOBILE_MONEY', libelle: 'Mobile money' },
  { code: 'CARTE', libelle: 'Carte bancaire' },
  { code: 'VIREMENT', libelle: 'Virement' },
  { code: 'CHEQUE', libelle: 'Chèque' }
];

export const ETATS_CHAMBRE: { code: EtatChambre; libelle: string }[] = [
  { code: 'PROPRE', libelle: 'Propre' },
  { code: 'SALE', libelle: 'À faire' },
  { code: 'EN_NETTOYAGE', libelle: 'En nettoyage' },
  { code: 'HORS_SERVICE', libelle: 'Hors service' }
];

export const STATUTS_RESERVATION: Record<StatutReservation, string> = {
  EN_ATTENTE_PAIEMENT: 'Acompte attendu',
  CONFIRMEE: 'Confirmée',
  EN_COURS: 'En séjour',
  TERMINEE: 'Partie',
  ANNULEE: 'Annulée',
  NO_SHOW: 'Non venue'
};

export const PIECES_IDENTITE = ['CNI', 'Passeport', 'Permis de conduire', 'Carte consulaire', 'Autre'];

export const libelleModeHotel = (m: string) => MODES_HOTEL.find((x) => x.code === m)?.libelle ?? m;
export const libelleEtat = (e: string) => ETATS_CHAMBRE.find((x) => x.code === e)?.libelle ?? e;
