/** Point de vente en mode bar / restaurant / cafe : salles, tables, commandes et preparation. */
import { ModePaiementPdv, PostePreparation, Ticket } from './pdv';

/** Dimensions du plan, en unites : les tables y sont placees en proportion. */
export const LARGEUR_PLAN = 100;
export const HAUTEUR_PLAN = 60;

export type FormeTable = 'CARREE' | 'RONDE' | 'RECTANGLE';

export interface Salle {
  id: number;
  nom: string;
  ordre: number;
  actif: boolean;
}

export interface TableRestaurant {
  id: number;
  salleId: number;
  nom: string;
  places: number;
  forme: FormeTable;
  posX: number;
  posY: number;
  largeur: number;
  hauteur: number;
  actif: boolean;
  /** Jeton imprime dans le code QR de la table. */
  jetonQr: string;
}

export interface TableRequete {
  salleId: number;
  nom: string;
  places?: number;
  forme?: FormeTable;
  posX?: number;
  posY?: number;
  largeur?: number;
  hauteur?: number;
  actif?: boolean;
}

export type StatutCommande = 'OUVERTE' | 'ENCAISSEE' | 'ANNULEE';

export type StatutLigneCommande =
  | 'PROPOSEE'
  | 'BROUILLON'
  | 'A_PREPARER'
  | 'EN_PREPARATION'
  | 'PRETE'
  | 'SERVIE'
  | 'ANNULEE';

/** Appel du client depuis le code QR de sa table. */
export type AppelClient = 'SERVEUR' | 'ADDITION';

export const LIBELLES_STATUT_LIGNE: Record<StatutLigneCommande, string> = {
  PROPOSEE: 'A valider',
  BROUILLON: 'A envoyer',
  A_PREPARER: 'Envoye',
  EN_PREPARATION: 'En preparation',
  PRETE: 'Pret a servir',
  SERVIE: 'Servi',
  ANNULEE: 'Annule'
};

export interface CommandeResume {
  /** Nul (0 ou null) pour une table tenue par un autre serveur : occupee, sans detail ni numero. */
  id: number;
  numero: string;
  tableId?: number;
  repere: string;
  serveurNom: string;
  couverts?: number;
  statut: StatutCommande;
  ouverteLe: string;
  additionLe?: string;
  total: number;
  resteAPayer: number;
  aEnvoyer: number;
  enPreparation: number;
  pretes: number;
  /** Articles commandes par le client depuis le code QR, en attente de validation. */
  aValider: number;
  appel?: AppelClient | null;
  appelLe?: string | null;
  /** Passee dans la boutique en ligne. */
  enLigne?: boolean;
  /** Depuis quand le client attend d'etre servi ; nul s'il n'attend rien. */
  attendDepuis?: string | null;
  /** Tables jointes pour un groupe : meme commande, meme addition. */
  tablesReunies?: { id: number; nom: string }[];
}

/** Cuisson, piment, supplements : choix proposes pour les plats de certaines categories. */
export interface GroupeOptions {
  id: number;
  nom: string;
  choixUnique: boolean;
  categorieIds: number[];
  choix: { libelle: string; prix: number }[];
}

export interface OptionChoisie {
  groupeId: number;
  libelle: string;
  prix: number;
}

export type StatutReservation = 'PREVUE' | 'ARRIVEE' | 'ABSENTE' | 'ANNULEE';

export interface Reservation {
  id: number;
  tableId: number;
  tableNom: string;
  nom: string;
  telephone?: string;
  couverts: number;
  dateHeure: string;
  note?: string;
  statut: StatutReservation;
}

export interface ReservationRequete {
  tableId: number;
  nom: string;
  telephone: string | null;
  couverts: number;
  dateHeure: string;
  note: string | null;
}

export interface LigneCommande {
  id: number;
  articleId: number;
  libelle: string;
  prixUnitaire: number;
  quantite: number;
  total: number;
  note?: string;
  poste: PostePreparation;
  statut: StatutLigneCommande;
  envoi?: number;
  envoyeeLe?: string;
  preteLe?: string;
  servieLe?: string;
  payee: boolean;
  annuleePar?: string;
  origine: 'SERVEUR' | 'CLIENT';
  options?: OptionChoisie[];
  /** Options et note reunies, comme la cuisine les lit. */
  consigne?: string;
}

export interface CommandeDetail {
  resume: CommandeResume;
  note?: string;
  fermeeLe?: string;
  lignes: LigneCommande[];
}

export interface TablePlan {
  table: TableRestaurant;
  commande?: CommandeResume | null;
  /** Client attendu dans les heures qui viennent. */
  reservation?: Reservation | null;
}

export interface PlanSalles {
  salles: { salle: Salle; tables: TablePlan[] }[];
  sansTable: CommandeResume[];
  /** Minutes d'attente avant l'alerte ; 0 : jamais. */
  delaiAlerteMinutes?: number;
}

export interface EncaissementCommande {
  /** Absent : tout ce qui reste a payer. Sinon, la part d'un convive. */
  lignes?: { ligneId: number; quantite: number }[];
  remise?: number;
  modePaiement: ModePaiementPdv;
  montantRecu?: number | null;
  referencePaiement?: string;
  clientNom?: string;
  /** Session de caisse choisie par le poste quand plusieurs sont ouvertes. */
  sessionId?: number | null;
  /** Note de chambre : le sejour de l'hotel qui paiera au depart. */
  sejourId?: number | null;
}

export interface ResultatEncaissement {
  ticket: Ticket;
  commande: CommandeDetail;
}

export interface LigneBon {
  id: number;
  libelle: string;
  quantite: number;
  note?: string;
  statut: StatutLigneCommande;
}

export interface Bon {
  commandeId: number;
  numero: string;
  repere: string;
  serveurNom: string;
  couverts?: number;
  envoi: number;
  envoyeLe: string;
  statut: StatutLigneCommande;
  lignes: LigneBon[];
}

// ------------------------------------------------- ecrans de preparation

export interface EcranPreparation {
  id: number;
  nom: string;
  actif: boolean;
  categories: { id: number; nom: string; couleur?: string; icone?: string }[];
  utilisateurs: { id: number; nomComplet: string; roles: string[]; actif: boolean }[];
  /** Faux pour un poste qui ne fait qu'imprimer. */
  afficherEcran: boolean;
  imprimanteId?: number;
  imprimanteNom?: string;
}

export interface ListeEcrans {
  ecrans: EcranPreparation[];
  /** Categories a preparer qu'aucun ecran actif ne recoit : leurs articles n'apparaitraient nulle part. */
  categoriesSansEcran: { id: number; nom: string; couleur?: string; icone?: string }[];
}

export interface EcranRequete {
  nom: string;
  actif?: boolean;
  categorieIds: number[];
  utilisateurIds: number[];
  afficherEcran?: boolean;
  imprimanteId?: number | null;
}

// ------------------------------------------------------------ impression des bons

export type ModeImprimante = 'NAVIGATEUR' | 'AGENT';

export interface Imprimante {
  id: number;
  nom: string;
  mode: ModeImprimante;
  adresseIp?: string;
  port: number;
  largeurPapier: 58 | 80;
  copies: number;
  coupe: boolean;
  bip: boolean;
  caisseId?: number;
  caisseNom?: string;
  actif: boolean;
  /** Postes qui envoient leurs bons a cette imprimante. */
  postes: string[];
  /** Bons en attente ou en echec. */
  enAttente: number;
}

export interface ImprimanteRequete {
  nom: string;
  mode: ModeImprimante;
  adresseIp?: string | null;
  port?: number | null;
  largeurPapier: number;
  copies: number;
  coupe: boolean;
  bip: boolean;
  caisseId?: number | null;
  actif: boolean;
}

export type TypeBon = 'BON' | 'ANNULATION' | 'DUPLICATA' | 'TEST';

/** Contenu d'un bon de preparation, sans prix. */
export interface BonCuisine {
  poste: string;
  type: TypeBon;
  repere: string;
  numero: string;
  envoi?: number;
  date: string;
  serveur?: string;
  caissier?: string;
  lignes: { quantite: number; libelle: string; note?: string }[];
  note?: string;
  largeurPapier: number;
  copies: number;
}

export interface TravailImpression {
  id: number;
  imprimanteId: number;
  imprimanteNom: string;
  imprimanteMode: ModeImprimante;
  type: TypeBon;
  statut: 'EN_ATTENTE' | 'EN_COURS' | 'IMPRIME' | 'ECHEC';
  reference: string;
  commandeId?: number;
  envoi?: number;
  venteId?: number;
  creeLe: string;
  imprimeLe?: string;
  imprimePar?: string;
  erreur?: string;
  bon: BonCuisine;
}

// ------------------------------------------------------------ code QR

export interface ReglagesRestauration {
  qrActif: boolean;
  qrValidation: boolean;
  messageAccueil?: string | null;
  /** Minutes d'attente avant l'alerte sur le plan de salle ; 0 : jamais. */
  delaiAlerteMinutes?: number;
}

/** Chambre de l'hotel ou poser un code QR de commande. */
export interface ChambreQr {
  id: number;
  numero: string;
  etage?: string | null;
  jetonQr: string;
}

/** Carte en ligne vue par le client qui a scanne le code QR de sa table. */
export interface CarteEnLigne {
  etablissement: string;
  logo?: string | null;
  messageAccueil?: string | null;
  table: string;
  commandeOuverte: boolean;
  /** Faux tant qu'aucune caisse n'est ouverte : ni commande ni appel depuis la table. */
  caisseOuverte: boolean;
  validationServeur: boolean;
  categories: { id: number; nom: string; couleur?: string; icone?: string }[];
  articles: { id: number; nom: string; categorieId?: number; prix: number; image?: string | null; disponible: boolean }[];
  suivi?: SuiviClient | null;
  options: GroupeOptions[];
  /** Nul depuis une table ; sinon « table » porte le numero de la chambre. */
  chambre?: { sejourEnCours: boolean; surLaNote: boolean } | null;
}

export interface SuiviClient {
  numero: string;
  lignes: { libelle: string; quantite: number; total: number; note?: string; statut: StatutLigneCommande }[];
  total: number;
  resteAPayer: number;
  appel?: AppelClient | null;
  appelLe?: string | null;
}
