/** Module Ecole et universite : scolarite, notes et bulletins, vie scolaire, emploi du temps, parents. */

export interface ReglagesEcole {
  poidsClasse: number;
  poidsComposition: number;
  seuilPassage: number;
  notifierAbsences: boolean;
  notifierBulletins: boolean;
  notifierPaiements: boolean;
  /** Heure attendue quand la classe n'a pas d'emploi du temps. */
  heureEntree: string;
  toleranceMinutes: number;
  notifierPointages: boolean;
  paiementEnLigne: boolean;
  preinscriptionEnLigne: boolean;
  signataire: string | null;
  ville: string | null;
  /** ECOLE ou UNIVERSITE (choisie a l'activation, lue ici). */
  variante?: string;
}

export interface Frais {
  id: number;
  anneeId: number;
  classeId: number | null;
  classe: string | null;
  libelle: string;
  montant: number;
  echeance: string | null;
  nouveauxSeulement: boolean;
  ordre: number;
  actif: boolean;
}

export interface Echeance {
  libelle: string;
  echeance: string | null;
  montant: number;
  paye: number;
  reste: number;
  enRetard: boolean;
}

export interface Situation {
  du: number;
  paye: number;
  reste: number;
  enRetard: number;
  echeances: Echeance[];
}

export interface Inscription {
  id: number;
  numero: string;
  eleveId: number;
  matricule: string;
  eleve: string;
  sexe: string | null;
  nomParent: string | null;
  telephoneParent: string | null;
  anneeId: number;
  classeId: number;
  classe: string;
  dateInscription: string;
  nouveau: boolean;
  redoublant: boolean;
  remise: number;
  motifRemise: string | null;
  statut: 'ACTIVE' | 'PARTI' | 'ANNULEE';
  decision: string | null;
  situation: Situation;
  /** Rendu une seule fois, a la creation de l'eleve. */
  motDePasseEleve: string | null;
}

export type ModePaiementEcole = 'ESPECES' | 'MOBILE_MONEY' | 'VIREMENT' | 'CHEQUE';

export const MODES_ECOLE: { code: ModePaiementEcole; libelle: string }[] = [
  { code: 'ESPECES', libelle: 'Espèces' },
  { code: 'MOBILE_MONEY', libelle: 'Mobile money' },
  { code: 'VIREMENT', libelle: 'Virement' },
  { code: 'CHEQUE', libelle: 'Chèque' }
];

export interface PaiementScolarite {
  id: number;
  numero: string;
  inscriptionId: number;
  eleve: string;
  matricule: string;
  classe: string;
  montant: number;
  datePaiement: string;
  mode: ModePaiementEcole;
  reference: string | null;
  payeur: string | null;
  auteur: string | null;
  statut: 'VALIDE' | 'ANNULE';
  motifAnnulation: string | null;
  resteApres: number | null;
}

export interface Evaluation {
  id: number;
  classeId: number;
  matiereId: number;
  matiere: string;
  periodeId: number;
  type: 'CLASSE' | 'COMPOSITION';
  libelle: string;
  dateEvaluation: string;
  bareme: number;
  poids: number;
  auteur: string | null;
  notees: number;
  effectif: number;
  moyenne: number | null;
}

export interface LigneSaisie {
  eleveId: number;
  matricule: string;
  eleve: string;
  note: number | null;
  absent: boolean;
}

export interface Saisie {
  evaluation: Evaluation;
  lignes: LigneSaisie[];
}

export interface LigneBulletinEcole {
  matiereId: number;
  matiere: string;
  coefficient: number;
  noteClasse: number | null;
  composition: number | null;
  moyenne: number | null;
  points: number | null;
  rang: number | null;
  moyenneClasse: number | null;
  appreciation: string | null;
}

export interface ResultatUe {
  ueId: number;
  code: string;
  nom: string;
  credits: number;
  moyenne: number | null;
  acquise: boolean;
  parCompensation: boolean;
}

export interface ResultatSemestre {
  ues: ResultatUe[];
  moyenne: number | null;
  creditsAcquis: number;
  creditsTotal: number;
  valide: boolean;
}

export interface BulletinEcole {
  eleveId: number;
  matricule: string;
  eleve: string;
  sexe: string | null;
  dateNaissance: string | null;
  classe: string;
  periode: string;
  annee: string | null;
  etablissement: string | null;
  adresseEtablissement: string | null;
  telephoneEtablissement: string | null;
  logo: string | null;
  lignes: LigneBulletinEcole[];
  totalCoefficients: number;
  totalPoints: number;
  moyenne: number | null;
  rang: number | null;
  effectif: number;
  moyenneClasse: number | null;
  plusForte: number | null;
  plusFaible: number | null;
  mention: string | null;
  moyenneAnnuelle: number | null;
  rangAnnuel: number | null;
  heuresAbsence: number;
  heuresJustifiees: number;
  retards: number;
  sanctions: number;
  appreciationConseil: string | null;
  decision: string | null;
  semestre: ResultatSemestre | null;
  publie: boolean;
  redoublant: boolean;
}

export interface SyntheseBulletins {
  classeId: number;
  classe: string;
  periodeId: number;
  periode: string;
  publie: boolean;
  universite: boolean;
  effectif: number;
  moyenneClasse: number | null;
  admis: number;
  bulletins: BulletinEcole[];
}

export interface Ue {
  id: number;
  classeId: number;
  periodeOrdre: number;
  code: string;
  nom: string;
  credits: number;
  matiereIds: number[];
  matieres: string[];
}

export type StatutAppel = 'PRESENT' | 'ABSENT' | 'RETARD';

export interface LigneFeuille {
  eleveId: number;
  matricule: string;
  eleve: string;
  statut: StatutAppel;
  minutesRetard: number | null;
  justifiee: boolean;
}

export interface Absence {
  id: number;
  eleveId: number;
  eleve: string;
  matricule: string;
  date: string;
  heureDebut: string | null;
  heureFin: string | null;
  type: 'ABSENCE' | 'RETARD';
  minutes: number;
  justifiee: boolean;
  motif: string | null;
  saisiPar: string | null;
}

export const TYPES_SANCTION: { code: string; libelle: string }[] = [
  { code: 'AVERTISSEMENT', libelle: 'Avertissement' },
  { code: 'BLAME', libelle: 'Blâme' },
  { code: 'RETENUE', libelle: 'Retenue' },
  { code: 'EXCLUSION_TEMPORAIRE', libelle: 'Exclusion temporaire' },
  { code: 'EXCLUSION_DEFINITIVE', libelle: 'Exclusion définitive' }
];

export interface Sanction {
  id: number;
  eleveId: number;
  eleve: string;
  date: string;
  type: string;
  motif: string;
  jours: number;
  auteur: string | null;
}

export interface SalleEcole {
  id: number;
  etablissementId: number;
  nom: string;
  capacite: number | null;
  actif: boolean;
}

export interface CoursEdt {
  id: number;
  classeId: number;
  classe: string;
  matiereId: number;
  matiere: string;
  profId: number | null;
  prof: string | null;
  salleId: number | null;
  salle: string | null;
  jour: number;
  heureDebut: string;
  heureFin: string;
}

export const JOURS = ['', 'Lundi', 'Mardi', 'Mercredi', 'Jeudi', 'Vendredi', 'Samedi', 'Dimanche'];

export interface CompteParent {
  telephone: string;
  nom: string | null;
  enfants: string[];
  compte: boolean;
  actif: boolean;
  motDePasseAChanger: boolean;
}

export interface AccesParent {
  telephone: string;
  motDePasse: string;
  codeEtablissement: string;
  envoyeWhatsApp: boolean;
}

// ------------------------------------------------------------------ espace parent

export interface EnfantParent {
  id: number;
  matricule: string;
  nom: string;
  classe: string | null;
  classeId: number | null;
  etablissement: string | null;
}

export interface ProfilParent {
  telephone: string;
  nom: string | null;
  motDePasseAChanger: boolean;
  enfants: EnfantParent[];
}

export interface SuiviEnfant {
  enfant: EnfantParent;
  /** La derniere inscription, precedee des annees qui restent a solder. */
  scolarites: Inscription[];
  bulletins: { periodeId: number; libelle: string }[];
  absences: Absence[];
  emploiDuTemps: CoursEdt[];
  cahier: Lecon[];
  pointages: { jour: string; heure: string; sens: SensPointage; retardMinutes: number }[];
  paiementEnLigne: boolean;
}

export interface PaiementEnLigne {
  identifiant: string;
  statut: 'ATTENTE' | 'PAYE' | 'ECHOUE';
  montant: number;
  message: string;
}

export function libelleDecision(d: string | null | undefined): string {
  return d === 'ADMIS' ? 'Admis(e) en classe supérieure' : d === 'REDOUBLE' ? 'Redouble' : d === 'EXCLU' ? 'Exclu(e)' : '';
}

/** Badges a imprimer. */
export type TypeBadge = 'ELEVE' | 'PROF' | 'PERSONNEL';

export interface Badge {
  /** COMPTE : prof ou personnel qui se connecte a Nova. */
  porteur: 'ELEVE' | 'COMPTE' | 'SANS_COMPTE';
  id: number;
  nom: string;
  /** Matricule de l'eleve ou numero du personnel, aussi porte par le code QR. */
  numero: string;
  fonction: string;
  dateNaissance?: string | null;
  photo?: string | null;
  /** Code QR en SVG. */
  qr: string;
}

export interface PlancheBadges {
  etablissement: string;
  telephone?: string | null;
  logo?: string | null;
  badges: Badge[];
}

// ------------------------------------------------------------------ pointage par badge

export type SensPointage = 'ENTREE' | 'SORTIE';

export interface Passage {
  id: number;
  nom: string;
  numero: string;
  fonction: string;
  sens: SensPointage;
  heure: string;
  retardMinutes: number;
  eleve: boolean;
  /** Badge deja lu dans ce sens : rien de nouveau n'est enregistre. */
  deja: boolean;
  photo?: string | null;
}

export interface NonPointe {
  eleveId: number;
  eleve: string;
  matricule: string;
  classe: string | null;
  telephoneParent: string | null;
  absenceNotee: boolean;
}

export interface JourneePointage {
  jour: string;
  presents: number;
  retards: number;
  inscrits: number;
  passages: Passage[];
  nonPointes: NonPointe[];
}

// ------------------------------------------------------------------ cahier de texte

export interface Lecon {
  id: number;
  classeId: number;
  matiereId: number;
  matiere: string;
  dateCours: string;
  lecon: string;
  devoirs: string | null;
  devoirsPour: string | null;
  auteur: string | null;
}

// ------------------------------------------------------------------ cantine, transport

export const TYPES_SERVICE: { code: string; libelle: string }[] = [
  { code: 'CANTINE', libelle: 'Cantine' },
  { code: 'TRANSPORT', libelle: 'Transport' },
  { code: 'AUTRE', libelle: 'Autre service' }
];

export interface ServiceEcole {
  id: number;
  type: string;
  nom: string;
  details: string | null;
  montant: number;
  mensuel: boolean;
  capacite: number | null;
  actif: boolean;
  abonnes: number;
}

export interface AbonnementService {
  id: number;
  serviceId: number;
  inscriptionId: number;
  eleve: string;
  matricule: string;
  classe: string;
  telephoneParent: string | null;
  debut: string;
  fin: string;
  montant: number;
  mensuel: boolean;
  arret: string | null;
  resteScolarite: number;
}

// ------------------------------------------------------------------ bibliotheque

export interface Livre {
  id: number;
  titre: string;
  auteur: string | null;
  reference: string | null;
  rayon: string | null;
  exemplaires: number;
  disponibles: number;
  actif: boolean;
}

export interface Emprunt {
  id: number;
  livreId: number;
  titre: string;
  reference: string | null;
  eleve: string;
  matricule: string;
  classe: string | null;
  emprunteLe: string;
  retourPrevu: string;
  renduLe: string | null;
  perdu: boolean;
  enRetard: boolean;
}

// ------------------------------------------------------------------ fin d'annee

export type DecisionPassage = 'ADMIS' | 'REDOUBLE' | 'EXCLU';

export interface LignePassage {
  eleveId: number;
  matricule: string;
  eleve: string;
  moyenne: number | null;
  decision: DecisionPassage | null;
  propose: DecisionPassage | null;
  reste: number;
  /** Classe de l'annee suivante, si l'eleve y est deja inscrit. */
  prochaineClasse: string | null;
}

export interface PassageClasse {
  classeId: number;
  classe: string;
  seuil: number;
  destinations: { classeId: number; classe: string; anneeId: number; annee: string }[];
  lignes: LignePassage[];
}

// ------------------------------------------------------------------ certificats

export const TYPES_CERTIFICAT: { code: string; libelle: string }[] = [
  { code: 'CERTIFICAT_SCOLARITE', libelle: 'Certificat de scolarité' },
  { code: 'ATTESTATION_INSCRIPTION', libelle: 'Attestation d\'inscription' },
  { code: 'RELEVE_NOTES', libelle: 'Relevé de notes' }
];

export interface LigneCertificat {
  id: number;
  numero: string;
  type: string;
  eleve: string;
  matricule: string;
  classe: string;
  delivreLe: string;
  delivrePar: string | null;
}

export interface Certificat {
  numero: string;
  type: string;
  delivreLe: string;
  etablissement: string;
  adresseEtablissement: string | null;
  telephoneEtablissement: string | null;
  logo: string | null;
  ville: string | null;
  signataire: string | null;
  eleve: string;
  matricule: string;
  sexe: string | null;
  dateNaissance: string | null;
  classe: string;
  annee: string;
  debutAnnee: string;
  finAnnee: string;
  numeroInscription: string;
  dateInscription: string;
  statut: string;
  bulletins: BulletinEcole[];
}

// ------------------------------------------------------------------ preinscriptions

export interface PreinscriptionEcole {
  id: number;
  numero: string;
  recueLe: string;
  classeId: number;
  classe: string;
  annee: string;
  nom: string;
  prenom: string;
  sexe: string;
  dateNaissance: string;
  nomParent: string;
  telephoneParent: string;
  ecoleOrigine: string | null;
  message: string | null;
  statut: 'ATTENTE' | 'ACCEPTEE' | 'REFUSEE';
  motifRefus: string | null;
  traitePar: string | null;
  pieces: { id: number; nom: string }[];
}

// ------------------------------------------------------------------ tableau de bord

export interface TableauBordEcole {
  effectif: number;
  filles: number;
  garcons: number;
  nouveaux: number;
  redoublants: number;
  du: number;
  paye: number;
  reste: number;
  enRetard: number;
  elevesEnRetard: number;
  encaisse: number;
  absences: number;
  retards: number;
  sanctions: number;
  presentsAujourdhui: number;
  retardsAujourdhui: number;
  preinscriptions: number;
  livresEnRetard: number;
  parJour: { date: string; encaisse: number; absences: number }[];
  classes: {
    id: number; nom: string; effectif: number; filles: number; garcons: number; du: number; paye: number; reste: number; enRetard: number;
    moyenne: number | null; heuresAbsence: number;
  }[];
  impayes: { inscriptionId: number; eleve: string; classe: string; enRetard: number; telephoneParent: string | null }[];
}
