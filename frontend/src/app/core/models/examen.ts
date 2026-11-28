/** Nova Examen : structure des etablissements, profs, eleves, examens et passation. */

export type Decoupage = 'TRIMESTRE' | 'SEMESTRE';
export type TypeExamen = 'DEVOIR' | 'EXAMEN' | 'ENTRAINEMENT' | 'CONCOURS';
export type StatutExamen = 'BROUILLON' | 'PUBLIE' | 'CLOS';
export type PhaseExamen = 'BROUILLON' | 'A_VENIR' | 'OUVERT' | 'TERMINE' | 'CLOS';
export type ReactionSortie = 'AVERTIR' | 'VERROUILLER' | 'SOUMETTRE';
export type TypeQuestion = 'QCM_UNIQUE' | 'QCM_MULTIPLE' | 'VRAI_FAUX' | 'REPONSE_COURTE' | 'NUMERIQUE' | 'APPARIEMENT'
  | 'ORDRE' | 'TEXTE_A_TROUS' | 'REDACTION' | 'FICHIER';
export type StatutCopie = 'EN_COURS' | 'VERROUILLEE' | 'REMISE';

export const LIBELLES_TYPE_EXAMEN: Record<TypeExamen, string> = {
  DEVOIR: 'Devoir', EXAMEN: 'Examen', ENTRAINEMENT: 'Entrainement', CONCOURS: 'Concours'
};

export const LIBELLES_PHASE: Record<PhaseExamen, string> = {
  BROUILLON: 'Brouillon', A_VENIR: 'A venir', OUVERT: 'En cours', TERMINE: 'Termine', CLOS: 'Clos'
};

export const LIBELLES_REACTION: Record<ReactionSortie, string> = {
  AVERTIR: 'Avertir l\'eleve et noter la sortie',
  VERROUILLER: 'Bloquer la copie jusqu\'au surveillant',
  SOUMETTRE: 'Remettre la copie d\'office'
};

export const TYPES_QUESTION: { code: TypeQuestion; libelle: string; aide: string }[] = [
  { code: 'QCM_UNIQUE', libelle: 'Choix unique', aide: 'Une seule bonne reponse parmi plusieurs choix' },
  { code: 'QCM_MULTIPLE', libelle: 'Choix multiples', aide: 'Plusieurs bonnes reponses a cocher' },
  { code: 'VRAI_FAUX', libelle: 'Vrai ou faux', aide: 'Une affirmation a juger' },
  { code: 'REPONSE_COURTE', libelle: 'Reponse courte', aide: 'Un mot ou une expression, compare aux reponses acceptees' },
  { code: 'NUMERIQUE', libelle: 'Nombre', aide: 'Une valeur, avec une tolerance et une unite' },
  { code: 'APPARIEMENT', libelle: 'Appariement', aide: 'Relier chaque element a son correspondant' },
  { code: 'ORDRE', libelle: 'Remettre en ordre', aide: 'Classer des etapes ou des elements' },
  { code: 'TEXTE_A_TROUS', libelle: 'Texte a trous', aide: 'Completer les trous marques [[1]], [[2]]...' },
  { code: 'REDACTION', libelle: 'Redaction', aide: 'Reponse libre, corrigee a la main' },
  { code: 'FICHIER', libelle: 'Fichier a remettre', aide: 'L\'eleve depose un fichier, corrige a la main' }
];

export function libelleTypeQuestion(t: TypeQuestion): string {
  return TYPES_QUESTION.find((x) => x.code === t)?.libelle ?? t;
}

// ------------------------------------------------------------------ structure

export interface Etablissement {
  id: number;
  nom: string;
  codePublic: string;
  adresse?: string | null;
  telephone?: string | null;
  actif: boolean;
}

export interface Periode {
  id: number;
  libelle: string;
  ordre: number;
  debut: string;
  fin: string;
}

export interface AnneeScolaire {
  id: number;
  etablissementId: number;
  libelle: string;
  debut: string;
  fin: string;
  decoupage: Decoupage;
  courante: boolean;
  periodes: Periode[];
}

export interface Filiere {
  id: number;
  etablissementId: number;
  nom: string;
}

export interface Classe {
  id: number;
  etablissementId: number;
  anneeId: number;
  annee?: string | null;
  filiereId?: number | null;
  filiere?: string | null;
  nom: string;
  niveau?: string | null;
  actif: boolean;
  eleves: number;
}

export interface Matiere {
  id: number;
  etablissementId: number;
  nom: string;
  code?: string | null;
  coefficient: number;
  actif: boolean;
}

export interface StructureEtablissement {
  etablissement: Etablissement;
  annees: AnneeScolaire[];
  filieres: Filiere[];
  classes: Classe[];
  matieres: Matiere[];
}

// ------------------------------------------------------------------ personnes

export interface Cours {
  id?: number;
  classeId: number;
  classe?: string;
  matiereId: number;
  matiere?: string;
  etablissementId?: number | null;
}

export interface Prof {
  id: number;
  utilisateurId: number;
  nomComplet: string;
  email?: string | null;
  telephone?: string | null;
  domaine?: string | null;
  actif: boolean;
  cours: Cours[];
}

export interface CompteLibre {
  id: number;
  nomComplet: string;
  email: string;
}

export interface Eleve {
  id: number;
  etablissementId: number;
  classeId?: number | null;
  classe?: string | null;
  matricule: string;
  nom: string;
  prenom?: string | null;
  nomComplet: string;
  sexe?: 'F' | 'M' | null;
  dateNaissance?: string | null;
  telephone?: string | null;
  email?: string | null;
  nomParent?: string | null;
  telephoneParent?: string | null;
  tiersTemps: boolean;
  actif: boolean;
  motDePasseAChanger: boolean;
}

export interface EleveRequete {
  etablissementId: number;
  classeId: number | null;
  matricule: string;
  nom: string;
  prenom: string;
  sexe: string;
  dateNaissance: string | null;
  telephone: string;
  email: string;
  nomParent: string;
  telephoneParent: string;
  tiersTemps: boolean;
  actif: boolean;
}

export interface EleveAvecMotDePasse {
  eleve: Eleve;
  motDePasse: string;
  codeEtablissement: string;
}

// ------------------------------------------------------------------ examens

export interface Libelle {
  id: number;
  nom: string;
}

export interface ExamenResume {
  id: number;
  etablissementId: number;
  titre: string;
  type: TypeExamen;
  statut: StatutExamen;
  phase: PhaseExamen;
  matiereId: number;
  matiere: string;
  periodeId?: number | null;
  classes: Libelle[];
  debut: string;
  fin: string;
  dureeMinutes: number;
  noteSur: number;
  questions: number;
  totalPoints: number;
  copies: number;
  remises: number;
  auteurId: number;
  auteur?: string | null;
  peutModifier: boolean;
  notesPubliees: boolean;
}

/** Reglages propres au type de question (voir ContenuQuestion cote serveur). */
export interface DonneesQuestion {
  choix?: { id: string; texte: string }[];
  bonnes?: string[];
  partiel?: boolean;
  bonne?: boolean;
  acceptees?: string[];
  sensibleCasse?: boolean;
  valeur?: number | null;
  tolerance?: number | null;
  unite?: string;
  paires?: { id: string; gauche: string; droite: string }[];
  elements?: { id: string; texte: string }[];
  texte?: string;
  trous?: { id: string; acceptees: string[] }[];
  motsMax?: number | null;
  extensions?: string[];
}

export interface QuestionExamen {
  id: number;
  ordre: number;
  type: TypeQuestion;
  enonce: string;
  points: number;
  dureeSecondes?: number | null;
  donnees: DonneesQuestion;
  explication?: string | null;
  mediaNom?: string | null;
  mediaNature?: 'IMAGE' | 'AUDIO' | 'VIDEO' | 'PDF' | null;
}

export interface QuestionRequete {
  type: TypeQuestion;
  enonce: string;
  points: number;
  dureeSecondes: number | null;
  donnees: DonneesQuestion;
  explication: string | null;
}

export interface ExamenDetail {
  resume: ExamenResume;
  consignes?: string | null;
  coefficient: number;
  codeAcces?: string | null;
  melangerQuestions: boolean;
  melangerReponses: boolean;
  retourArriere: boolean;
  pleinEcran: boolean;
  bloquerCopier: boolean;
  filigrane: boolean;
  reactionSortie: ReactionSortie;
  sortiesTolerees: number;
  camera: boolean;
  cameraIntervalleSecondes: number;
  tiersTempsPourcent: number;
  corrigeVisible: boolean;
  questionsFigees: boolean;
  questions: QuestionExamen[];
}

export interface ExamenRequete {
  etablissementId: number;
  matiereId: number | null;
  periodeId: number | null;
  classes: number[];
  titre: string;
  consignes: string;
  type: TypeExamen;
  debut: string;
  fin: string;
  dureeMinutes: number;
  noteSur: number;
  coefficient: number;
  codeAcces: string;
  melangerQuestions: boolean;
  melangerReponses: boolean;
  retourArriere: boolean;
  pleinEcran: boolean;
  bloquerCopier: boolean;
  filigrane: boolean;
  reactionSortie: ReactionSortie;
  sortiesTolerees: number;
  camera: boolean;
  cameraIntervalleSecondes: number;
  tiersTempsPourcent: number;
}

// ------------------------------------------------------------------ suivi des copies

export type EtatLigneSuivi = 'PAS_COMMENCE' | 'ABSENT' | 'EN_COURS' | 'TEMPS_ECOULE' | 'VERROUILLEE' | 'REMISE';

export const LIBELLES_ETAT_SUIVI: Record<EtatLigneSuivi, string> = {
  PAS_COMMENCE: 'Pas commence', ABSENT: 'Absent', EN_COURS: 'En cours', TEMPS_ECOULE: 'Temps ecoule',
  VERROUILLEE: 'Bloquee', REMISE: 'Remise'
};

export interface LigneSuivi {
  eleveId: number;
  matricule: string;
  eleve: string;
  classe?: string | null;
  tiersTemps: boolean;
  copieId?: number | null;
  etat: EtatLigneSuivi;
  commenceeLe?: string | null;
  finPrevue?: string | null;
  remiseLe?: string | null;
  remiseAuto: boolean;
  motifRemise?: string | null;
  remiseTardive: boolean;
  sorties: number;
  incidents: number;
  pointsAuto?: number | null;
  aCorriger: boolean;
  note?: number | null;
}

export interface SuiviExamen {
  examenId: number;
  titre: string;
  phase: PhaseExamen;
  sortiesTolerees: number;
  maintenant: string;
  attendus: number;
  commences: number;
  enCours: number;
  verrouillees: number;
  remises: number;
  lignes: LigneSuivi[];
}

export interface IncidentCopie {
  id: number;
  type: string;
  survenuLe: string;
  detail?: string | null;
}

export const LIBELLES_INCIDENT: Record<string, string> = {
  SORTIE_ECRAN: 'A quitte l\'ecran de l\'examen',
  SORTIE_PLEIN_ECRAN: 'A quitte le plein ecran',
  RETOUR: 'Est revenu dans l\'examen',
  COPIER: 'Tentative de copier',
  COLLER: 'Tentative de coller',
  CLIC_DROIT: 'Clic droit',
  RACCOURCI: 'Raccourci clavier bloque',
  PERTE_RESEAU: 'Reseau perdu',
  RETOUR_RESEAU: 'Reseau retrouve',
  IMPRESSION: 'Tentative d\'impression',
  CAMERA_REFUSEE: 'Camera refusee',
  TEMPS_QUESTION_ECOULE: 'Temps d\'une question ecoule',
  OUTILS_DEVELOPPEUR: 'Outils du navigateur ouverts',
  ECRAN_REDIMENSIONNE: 'Fenetre redimensionnee',
  VERROUILLAGE: 'Copie bloquee',
  DEBLOCAGE: 'Copie debloquee',
  TEMPS_AJOUTE: 'Temps ajoute',
  REMISE: 'Copie remise'
};

// ------------------------------------------------------------------ espace eleve

export interface ProfilEleve {
  id: number;
  matricule: string;
  nomComplet: string;
  classe?: string | null;
  etablissement: string;
  codeEtablissement: string;
  motDePasseAChanger: boolean;
  tiersTemps: boolean;
}

export interface OuvertureSession {
  jeton: string;
  expireLe: string;
  eleve: ProfilEleve;
}

export type EtatExamenEleve = 'A_VENIR' | 'DISPONIBLE' | 'EN_COURS' | 'VERROUILLEE' | 'REMISE' | 'MANQUE';

export interface ExamenEleve {
  id: number;
  titre: string;
  type: TypeExamen;
  matiere: string;
  debut: string;
  fin: string;
  dureeMinutes: number;
  dureeEffectiveMinutes: number;
  codeRequis: boolean;
  etat: EtatExamenEleve;
  copieId?: number | null;
  note?: number | null;
  noteSur: number;
  questions: number;
}

/** Ce que l'eleve voit d'une question : jamais les bonnes reponses. */
export interface ContenuEleve {
  choix?: { id: string; texte: string }[];
  nombreBonnes?: number;
  unite?: string;
  gauche?: { id: string; texte: string }[];
  droite?: { id: string; texte: string }[];
  elements?: { id: string; texte: string }[];
  texte?: string;
  trous?: string[];
  motsMax?: number;
  extensions?: string[];
}

export interface QuestionEleve {
  id: number;
  numero: number;
  type: TypeQuestion;
  enonce: string;
  points: number;
  dureeSecondes?: number | null;
  contenu: ContenuEleve;
  mediaNature?: 'IMAGE' | 'AUDIO' | 'VIDEO' | 'PDF' | null;
}

export interface ReponseEnregistree {
  questionId: number;
  valeur: unknown;
  fichierNom?: string | null;
  reponduLe?: string | null;
}

export interface Passation {
  copieId: number;
  examenId: number;
  titre: string;
  matiere: string;
  consignes?: string | null;
  type: TypeExamen;
  statut: StatutCopie;
  commenceeLe: string;
  finPrevue: string;
  maintenant: string;
  sorties: number;
  sortiesTolerees: number;
  reactionSortie: ReactionSortie;
  retourArriere: boolean;
  pleinEcran: boolean;
  bloquerCopier: boolean;
  filigrane: boolean;
  camera: boolean;
  cameraIntervalleSecondes: number;
  eleve: string;
  matricule: string;
  questions: QuestionEleve[];
  reponses: ReponseEnregistree[];
}

export interface EtatCopie {
  copieId: number;
  statut: StatutCopie;
  sorties: number;
  sortiesTolerees: number;
  finPrevue: string;
  maintenant: string;
  acceptees: number;
  refusees: number;
  remiseTardive: boolean;
  message?: string | null;
}
