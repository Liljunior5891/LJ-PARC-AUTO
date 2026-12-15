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

export const TYPES_QUESTION: { code: TypeQuestion; libelle: string; aide: string; icone: string }[] = [
  { code: 'QCM_UNIQUE', libelle: 'Choix unique', aide: 'Une seule bonne reponse parmi plusieurs choix', icone: 'coche' },
  { code: 'QCM_MULTIPLE', libelle: 'Choix multiples', aide: 'Plusieurs bonnes reponses a cocher', icone: 'liste' },
  { code: 'VRAI_FAUX', libelle: 'Vrai ou faux', aide: 'Une affirmation a juger', icone: 'cible' },
  { code: 'REPONSE_COURTE', libelle: 'Reponse courte', aide: 'Un mot ou une expression, compare aux reponses acceptees', icone: 'crayon' },
  { code: 'NUMERIQUE', libelle: 'Nombre', aide: 'Une valeur, avec une tolerance et une unite', icone: 'barres' },
  { code: 'APPARIEMENT', libelle: 'Appariement', aide: 'Relier chaque element a son correspondant', icone: 'transfert' },
  { code: 'ORDRE', libelle: 'Remettre en ordre', aide: 'Classer des etapes ou des elements', icone: 'blocs' },
  { code: 'TEXTE_A_TROUS', libelle: 'Texte a trous', aide: 'Completer les trous marques [[1]], [[2]]...', icone: 'document' },
  { code: 'REDACTION', libelle: 'Redaction', aide: 'Reponse libre, corrigee a la main', icone: 'livre' },
  { code: 'FICHIER', libelle: 'Fichier a remettre', aide: 'L\'eleve depose un fichier, corrige a la main', icone: 'telecharger' }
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
  logo: boolean;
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
  /** Coefficients propres a la classe (matiere -> coefficient) ; les autres matieres gardent celui de l'etablissement. */
  coefficients: Record<number, number>;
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
  aCorriger: number;
  entreeQr: boolean;
}

/** Reglages propres au type de question (voir ContenuQuestion cote serveur). */
export interface DonneesQuestion {
  choix?: { id: string; texte: string; image?: string | null }[];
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
  entreeQr: boolean;
  anonymat: boolean;
  doubleCorrection: boolean;
  ecartArbitrage: number;
  certificat: boolean;
  seuilCertificat?: number | null;
  intituleCertificat?: string | null;
  inscriptionPublique: boolean;
  fraisInscription: number;
  placesMax?: number | null;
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
  entreeQr: boolean;
  anonymat: boolean;
  doubleCorrection: boolean;
  ecartArbitrage: number;
  certificat: boolean;
  seuilCertificat: number | null;
  intituleCertificat: string;
  inscriptionPublique: boolean;
  fraisInscription: number;
  placesMax: number | null;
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
  entreeSalleLe?: string | null;
  dernierePhotoId?: number | null;
  etatCorrection?: EtatCorrection | null;
}

export interface SuiviExamen {
  examenId: number;
  titre: string;
  phase: PhaseExamen;
  sortiesTolerees: number;
  maintenant: string;
  entreeQr: boolean;
  camera: boolean;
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
  logo: boolean;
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
  entreeSalle: boolean;
  resultatDisponible: boolean;
  tentative: number;
  peutRecommencer: boolean;
  meilleureNote?: number | null;
  certificat: boolean;
  /** Copie remise mais pas encore corrigee, examen ouvert : l'eleve peut la reprendre. */
  peutModifier: boolean;
}

/** Ce que l'eleve voit d'une question : jamais les bonnes reponses. */
export interface ContenuEleve {
  choix?: { id: string; texte: string; image?: string | null; lettre?: string }[];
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
  /** Codes de prolongation du surveillant acceptes (copie hors ligne ou kit de salle). */
  codesProlongation?: boolean;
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

// ------------------------------------------------------------------ phase 2 : correction, publication, salle, camera

export type EtatCorrection = 'A_CORRIGER' | 'SECOND_TOUR' | 'ARBITRAGE' | 'CORRIGEE';

export const LIBELLES_ETAT_CORRECTION: Record<EtatCorrection, string> = {
  A_CORRIGER: 'A corriger', SECOND_TOUR: 'Second correcteur', ARBITRAGE: 'Arbitrage', CORRIGEE: 'Corrigee'
};

export interface TourCorrection {
  tour: number;
  correcteur?: string | null;
  moi: boolean;
  terminee: boolean;
  total?: number | null;
}

export interface LigneCorrection {
  copieId: number;
  libelle: string;
  classe?: string | null;
  etat: EtatCorrection;
  note?: number | null;
  pointsAuto?: number | null;
  remiseTardive: boolean;
  remiseAuto: boolean;
  tours: TourCorrection[];
  monTour?: number | null;
}

export interface ListeCorrection {
  examenId: number;
  titre: string;
  type: TypeExamen;
  noteSur: number;
  totalPoints: number;
  anonyme: boolean;
  doubleCorrection: boolean;
  ecartArbitrage: number;
  notesPubliees: boolean;
  notesPublieesLe?: string | null;
  corrigeVisible: boolean;
  arbitre: boolean;
  fenetreOuverte: boolean;
  enCours: number;
  aCorriger: number;
  secondTour: number;
  arbitrage: number;
  corrigees: number;
  copies: LigneCorrection[];
}

export interface PointsTour {
  tour: number;
  correcteur?: string | null;
  points?: number | null;
  commentaire?: string | null;
}

export interface QuestionCorrection {
  questionId: number;
  numero: number;
  type: TypeQuestion;
  enonce: string;
  pointsMax: number;
  automatique: boolean;
  repondu: boolean;
  reponse?: string | null;
  fichierNom?: string | null;
  attendue?: string | null;
  explication?: string | null;
  pointsAuto?: number | null;
  points?: number | null;
  commentaire?: string | null;
  autresTours: PointsTour[];
}

export interface FicheCorrection {
  copieId: number;
  examenId: number;
  titre: string;
  libelle: string;
  classe?: string | null;
  etat: EtatCorrection;
  tour: number;
  doubleCorrection: boolean;
  terminee: boolean;
  lectureSeule: boolean;
  motifLectureSeule?: string | null;
  noteSur: number;
  totalPoints: number;
  note?: number | null;
  remiseTardive: boolean;
  motifRemise?: string | null;
  questions: QuestionCorrection[];
  precedente?: number | null;
  suivante?: number | null;
}

export interface SaisieCorrection {
  tour: number;
  points: Record<number, { points: number | null; commentaire: string | null }>;
  terminer: boolean;
}

export interface EntreeSalle {
  examenId: number;
  titre: string;
  code: string;
  adresse: string;
  svg: string;
  secondesRestantes: number;
}

export interface PhotoCopie {
  id: number;
  priseLe: string;
}

export interface LigneResultat {
  numero: number;
  type: TypeQuestion;
  enonce: string;
  pointsMax: number;
  points: number;
  commentaire?: string | null;
  votreReponse?: string | null;
  bonneReponse?: string | null;
  explication?: string | null;
}

export interface ResultatEleve {
  copieId: number;
  titre: string;
  matiere: string;
  type: TypeExamen;
  note?: number | null;
  noteSur: number;
  publieesLe?: string | null;
  corrigeVisible: boolean;
  moyenne?: number | null;
  noteMin?: number | null;
  noteMax?: number | null;
  notes: number;
  questions: LigneResultat[];
  tentative: number;
  meilleureNote?: number | null;
  certificat: boolean;
  /** Examen termine : la copie corrigee se telecharge en PDF. */
  telechargeable: boolean;
}

// ------------------------------------------------------------------ tableaux de bord

export interface TableauProf {
  examensAVenir: number;
  examensEnCours: number;
  copiesACorriger: number;
  moyenne?: number | null;
  reussite: number;
  prochains: { id: number; titre: string; matiere: string; debut: string; fin: string; phase: string; copies: number }[];
  aCorriger: { examenId: number; titre: string; matiere: string; copies: number }[];
  resultats: { classe: string; matiere: string; moyenne?: number | null; reussite: number; notes: number }[];
  enDifficulte: { id: number; nom: string; matricule: string; classe?: string | null; moyenne: number; notes: number }[];
  /** Habilitations du profil : notes (admin, prof), copies a corriger (admin, prof, correcteur). */
  voitNotes: boolean;
  corrige: boolean;
}

export interface TableauEleve {
  moyenne?: number | null;
  rang?: number | null;
  effectif: number;
  moyenneClasse?: number | null;
  examensAVenir: number;
  prochains: ExamenEleve[];
  notes: { copieId: number; titre: string; matiere: string; date: string; note: number; noteSur: number; sur20: number }[];
  matieres: { matiere: string; coefficient: number; moyenne?: number | null; moyenneClasse?: number | null }[];
}

// ------------------------------------------------------------------ statistiques

export interface TrancheNotes {
  libelle: string;
  nombre: number;
}

export interface ChoixStat {
  id: string;
  texte: string;
  bonne: boolean;
  nombre: number;
}

export interface QuestionStat {
  questionId: number;
  numero: number;
  type: TypeQuestion;
  enonce: string;
  pointsMax: number;
  moyenne?: number | null;
  corrigees: number;
  reussite: number;
  partiel: number;
  echec: number;
  sansReponse: number;
  choix: ChoixStat[];
}

export interface ClasseStat {
  classe: string;
  attendus: number;
  copies: number;
  moyenne?: number | null;
}

export interface StatistiquesExamen {
  examenId: number;
  titre: string;
  type: TypeExamen;
  noteSur: number;
  notesPubliees: boolean;
  attendus: number;
  copies: number;
  notees: number;
  moyenne?: number | null;
  mediane?: number | null;
  min?: number | null;
  max?: number | null;
  ecartType?: number | null;
  tauxReussite: number;
  repartition: TrancheNotes[];
  classes: ClasseStat[];
  questions: QuestionStat[];
}

// ------------------------------------------------------------------ bulletins

export interface MatiereBulletin {
  matiereId: number;
  nom: string;
  coefficient: number;
}

export interface NoteMatiere {
  matiereId: number;
  moyenne?: number | null;
  notes: number;
  examens: number;
}

export interface LigneBulletin {
  eleveId: number;
  matricule: string;
  nom: string;
  notes: NoteMatiere[];
  moyenne?: number | null;
  rang?: number | null;
}

export interface StatMatiere {
  matiereId: number;
  moyenne?: number | null;
  min?: number | null;
  max?: number | null;
}

export interface BulletinClasse {
  classeId: number;
  classe: string;
  periodeId?: number | null;
  periode: string;
  annee: string;
  etablissement: string;
  examens: number;
  matieres: MatiereBulletin[];
  eleves: LigneBulletin[];
  stats: StatMatiere[];
  moyenneClasse?: number | null;
  moyenneMin?: number | null;
  moyenneMax?: number | null;
}

export interface PeriodeEleve {
  id: number | null;
  libelle: string;
  notes: boolean;
}

// ------------------------------------------------------------------ certificats

export interface CertificatVue {
  id: number;
  copieId: number;
  eleve: string;
  matricule: string;
  note: number;
  code: string;
  delivreLe: string;
  revoque: boolean;
}

export interface VerificationCertificat {
  valide: boolean;
  revoque: boolean;
  candidat: string;
  examen: string;
  matiere: string;
  etablissement: string;
  organisation: string;
  note?: number | null;
  noteSur: number;
  mention?: string | null;
  delivreLe: string;
  code: string;
}

// ------------------------------------------------------------------ import Excel

export interface ErreurImport {
  ligne: number;
  message: string;
}

export interface EleveImporte {
  ligne: number;
  matricule: string;
  nom: string;
  classe?: string | null;
  motDePasse: string;
  telephone?: string | null;
}

export interface ResultatImportEleves {
  lues: number;
  creees: number;
  codeEtablissement: string;
  eleves: EleveImporte[];
  erreurs: ErreurImport[];
  messages: number;
  classesCreees: string[];
}

export interface ResultatImportQuestions {
  lues: number;
  creees: number;
  erreurs: ErreurImport[];
}

// ------------------------------------------------------------------ concours

export interface ConcoursPublic {
  id: number;
  titre: string;
  matiere: string;
  consignes?: string | null;
  debut: string;
  fin: string;
  dureeMinutes: number;
  frais: number;
  placesRestantes?: number | null;
  paiementEnLigne: boolean;
  inscriptionOuverte: boolean;
  etablissement: string;
}

export interface DemandeInscription {
  nom: string;
  prenom: string;
  dateNaissance: string | null;
  telephone: string;
  email: string;
  reseau: 'FLOOZ' | 'TMONEY' | '';
  telephonePaiement: string;
}

export interface SuiviInscription {
  jeton?: string | null;
  statut: 'EN_ATTENTE' | 'PAYEE' | 'ECHOUEE';
  concours: string;
  montant: number;
  message: string;
  codeEtablissement: string;
  matricule?: string | null;
  motDePasse?: string | null;
  debut: string;
  fin: string;
}

export interface InscriptionVue {
  id: number;
  candidat: string;
  telephone: string;
  email?: string | null;
  statut: 'EN_ATTENTE' | 'PAYEE' | 'ECHOUEE';
  montant: number;
  reseau?: string | null;
  creeLe: string;
  payeeLe?: string | null;
  matricule?: string | null;
  referencePaiement?: string | null;
}

export interface ListeInscriptions {
  payees: number;
  enAttente: number;
  encaisse: number;
  inscriptions: InscriptionVue[];
}

// ------------------------------------------------------------------ IA

export interface SuggestionIa {
  points: number;
  pointsMax: number;
  commentaire: string;
  justification: string;
}

// ------------------------------------------------------------------ sans internet

export interface CodesHorsLigne {
  examenId: number;
  titre: string;
  codeDepart: string;
  prolongations: { minutes: number; numero: number; code: string }[];
  sujetsTelecharges: number;
}

export interface ResultatImportCopie {
  fichier: string;
  accepte: boolean;
  eleve?: string | null;
  message: string;
}

// ------------------------------------------------------------------ kit de salle

export interface ExamenKit {
  id: number;
  titre: string;
  codeEtablissement: string | null;
  debut: string;
  fin: string;
  dureeMinutes: number;
  serveur: string;
  importeLe: string | null;
  elevesAttendus: number;
  questions: number;
  copies: number;
  enCours: number;
  remises: number;
  envoyees: number;
  refusees: number;
  aEnvoyer: number;
  dernierEnvoi: string | null;
  messageEnvoi: string | null;
}
