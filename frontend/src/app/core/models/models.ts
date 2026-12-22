/** Types partages avec l'API Nova. */

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export type Role =
  | 'SUPER_ADMIN'
  | 'ADMIN'
  | 'GESTIONNAIRE_PARC'
  | 'CHAUFFEUR'
  | 'GERANT'
  | 'CAISSIER'
  | 'SERVEUR'
  | 'PREPARATEUR'
  | 'MAGASINIER'
  /** Point de vente, option « benefices des associes » : toujours accompagne du profil ADMIN. */
  | 'ASSOCIE'
  /** Agences multiservices : superviseur des agences qui lui sont confiees. */
  | 'SUPERVISEUR_AGENCE'
  /** Agences multiservices : caissier d'une agence. */
  | 'CAISSIER_AGENCE'
  /** Nova Examen : cree et suit les examens de ses cours. */
  | 'PROF'
  /** Nova Examen : surveille les examens en cours. */
  | 'SURVEILLANT'
  /** Nova Examen : corrige les copies. */
  | 'CORRECTEUR'
  /** Paie et RH : personnel, avances, bulletins et paiement des salaires. */
  | 'RESPONSABLE_RH'
  | 'COMPTABLE'
  /** Module Ecole : inscriptions, scolarite et encaissements, absences. */
  | 'SECRETARIAT_ECOLE'
  /** Hotellerie : reservations, arrivees, departs et encaissements. */
  | 'RECEPTIONNISTE'
  /** Hotellerie : etat des chambres, menage et maintenance. */
  | 'GOUVERNANTE';

/** Modules de la plateforme ; une entreprise n'accede qu'a ceux qu'elle a actives. */
export type CodeModule = 'GESTION_PARC' | 'POINT_DE_VENTE' | 'MARKETPLACE' | 'AGENCES' | 'PRESENCE' | 'EXAMEN' | 'PAIE' | 'COMPTABILITE' | 'ECOLE' | 'HOTEL';

export interface UtilisateurCourant {
  id: number;
  email: string;
  nomComplet: string;
  chauffeurId?: number;
  roles: Role[];
  /** Absente pour l'administrateur de la plateforme. */
  entrepriseId?: number;
  entrepriseNom?: string;
  modules: CodeModule[];
  /** Type d'activite des modules qui se declinent (POINT_DE_VENTE : BOUTIQUE ou RESTAURATION). */
  variantes?: Partial<Record<CodeModule, string>>;
  /** Mot de passe provisoire : « Mon compte » s'ouvre pour le changer, rien d'autre n'est permis. */
  motDePasseAChanger?: boolean;
  /** Double authentification active sur ce compte. */
  deuxFacteursActif?: boolean;
  /** Super-administrateur sans double authentification : « Mon compte » s'ouvre pour l'activer. */
  deuxFacteursAActiver?: boolean;
  /** Assistance du super-administrateur dans cette entreprise : CONSULTATION ou INTERVENTION. */
  assistance?: 'CONSULTATION' | 'INTERVENTION' | null;
}

export interface LoginResponse {
  /** Absent quand la double authentification demande d'abord le code. */
  token: string;
  expiresIn: number;
  utilisateur: UtilisateurCourant;
  /** Mot de passe bon, double authentification active : a echanger contre une session avec le code. */
  jetonDeuxFacteurs?: string;
}

export type StatutCamion =
  | 'DISPONIBLE'
  | 'EN_LOCATION'
  | 'EN_MISSION'
  | 'EN_LIVRAISON'
  | 'EN_MAINTENANCE'
  | 'IMMOBILISE'
  | 'ACCIDENTE'
  | 'HORS_SERVICE'
  | 'VENDU';

export type TypeCarburant = 'DIESEL' | 'ESSENCE' | 'GPL' | 'ELECTRIQUE' | 'HYBRIDE' | 'AUTRE';

/** Entree de referentiel (type de vehicule, couleur). */
export interface Referentiel {
  id: number;
  libelle: string;
  complement?: string;
  /** Types de vehicule : famille et dessin de la carte. */
  categorie?: CategorieVehicule;
  dessin?: string;
}

/** Familles de vehicules : elles filtrent les types et les marques a la saisie. */
export type CategorieVehicule = 'VOITURE' | 'UTILITAIRE' | 'CAMION' | 'ENGIN';

/** Types proposes pour une famille ; « Autre » (sans famille) reste toujours propose. */
export function typesDeFamille(types: Referentiel[], famille: CategorieVehicule | null): Referentiel[] {
  return famille ? types.filter((t) => !t.categorie || t.categorie === famille) : types;
}

/** Marques qui fabriquent dans la famille ; une marque sans famille reste proposee. */
export function marquesDeFamille(marques: MarqueCamion[], famille: CategorieVehicule | null): MarqueCamion[] {
  return famille ? marques.filter((m) => !m.categories?.length || m.categories.includes(famille)) : marques;
}

export const CATEGORIES_VEHICULE: { valeur: CategorieVehicule; libelle: string }[] = [
  { valeur: 'VOITURE', libelle: 'Voiture' },
  { valeur: 'UTILITAIRE', libelle: 'Utilitaire, minibus et bus' },
  { valeur: 'CAMION', libelle: 'Camion et poids lourd' },
  { valeur: 'ENGIN', libelle: 'Engin de chantier' }
];

export interface Camion {
  id: number;
  immatriculation: string;
  /** Marque du referentiel, porteuse du logo. */
  marqueId?: number;
  marque?: string;
  marqueLogoUrl?: string;
  marqueCouleur?: string;
  marqueMonogramme?: string;
  modele?: string;
  annee?: number;
  typeId?: number;
  type?: string;
  typeCategorie?: CategorieVehicule;
  /** Dessin de profil de la carte (berline, suv, benne...). */
  typeDessin?: string;
  categorie?: string;
  numeroChassis?: string;
  numeroMoteur?: string;
  couleurId?: number;
  couleur?: string;
  couleurCodeHexa?: string;
  capaciteTonnes?: number;
  typeCarburant?: TypeCarburant;
  dateAcquisition?: string;
  prixAchat?: number;
  kilometrageInitial: number;
  kilometrageActuel: number;
  kilometrageParcouru: number;
  statut: StatutCamion;
  statutLibelle: string;
  photoUrl?: string;
  gpsDeviceId?: string;
  observations?: string;
  actif: boolean;
}

export type CamionRequete = Omit<
  Camion,
  | 'id'
  | 'statutLibelle'
  | 'kilometrageParcouru'
  | 'marqueLogoUrl'
  | 'marqueCouleur'
  | 'marqueMonogramme'
  | 'couleurCodeHexa'
>;

/** Historique du compteur kilometrique (remarque 5). */
export type SourceReleve = 'MISSION' | 'CARBURANT' | 'DEPENSE' | 'ENTRETIEN' | 'GPS' | 'SAISIE';

export interface ReleveOdometre {
  date: string;
  kilometrage: number;
  distanceDepuisPrecedent?: number;
  source: SourceReleve;
  libelle?: string;
  reference?: string;
  chauffeurNom?: string;
}

export interface Odometre {
  camionId: number;
  immatriculation: string;
  debut: string;
  fin: string;
  kilometrageActuel: number;
  distanceSurPeriode: number;
  nombreReleves: number;
  moyenneKmParJour: number;
  releves: ReleveOdometre[];
}

export const LIBELLES_SOURCE_RELEVE: Record<SourceReleve, string> = {
  MISSION: 'Mission',
  CARBURANT: 'Plein de carburant',
  DEPENSE: 'Depense',
  ENTRETIEN: 'Entretien',
  GPS: 'Traceur GPS',
  SAISIE: 'Saisie manuelle'
};

/** Marque du referentiel (chapitre 6). */
export interface MarqueCamion {
  id: number;
  nom: string;
  logoUrl?: string;
  couleur?: string;
  monogramme: string;
  pays?: string;
  /** Familles ou la marque fabrique ; vide = toutes. */
  categories: CategorieVehicule[];
  ordre: number;
  actif: boolean;
}

export type StatutChauffeur = 'ACTIF' | 'EN_MISSION' | 'EN_CONGE' | 'SUSPENDU' | 'INACTIF';

export interface Chauffeur {
  id: number;
  matricule: string;
  nom: string;
  prenom: string;
  nomComplet: string;
  photoUrl?: string;
  telephone: string;
  telephoneUrgence?: string;
  email?: string;
  adresse?: string;
  dateNaissance?: string;
  numeroPermis?: string;
  categoriesPermis?: string;
  permisObtention?: string;
  permisExpiration?: string;
  permisBientotExpire: boolean;
  dateEmbauche?: string;
  salaireMensuel?: number;
  garantNom?: string;
  garantLien?: string;
  garantTelephone?: string;
  garantTelephoneSecondaire?: string;
  garantAdresse?: string;
  garantProfession?: string;
  garantPieceIdentite?: string;
  garantRenseigne?: boolean;
  statut: StatutChauffeur;
  statutLibelle: string;
  observations?: string;
  actif: boolean;
  typeChauffeur: TypeChauffeur;
  typeChauffeurLibelle?: string;
  /** CDI ou CDD, pour un salarie. */
  typeContrat?: string;
  dateFinContrat?: string;
  numeroCnss?: string;
  /** Remuneration d'un journalier ou d'un prestataire, dans l'unite uniteTarif. */
  tarif?: number;
  uniteTarif?: 'JOUR' | 'VOYAGE' | 'MOIS';
  identifiantFiscal?: string;
  groupeSanguin?: string;
}

export type TypeChauffeur = 'SALARIE' | 'JOURNALIER' | 'PRESTATAIRE';

export type ChauffeurRequete = Omit<
  Chauffeur,
  'id' | 'nomComplet' | 'statutLibelle' | 'permisBientotExpire' | 'garantRenseigne' | 'typeChauffeurLibelle'
>;

export interface Affectation {
  id: number;
  camionId: number;
  camionImmatriculation: string;
  camionMarque?: string;
  chauffeurId: number;
  chauffeurNom: string;
  dateDebut: string;
  dateFin?: string;
  enCours: boolean;
  motif?: string;
  observations?: string;
}

export interface AffectationRequete {
  camionId: number;
  chauffeurId: number;
  dateDebut: string;
  dateFin?: string | null;
  motif?: string;
  observations?: string;
}

export type ProprietaireDocument = 'CAMION' | 'CHAUFFEUR' | 'CLIENT' | 'CLIENT_PDV' | 'FOURNISSEUR_PDV';

export type TypeDocument =
  | 'CARTE_GRISE'
  | 'ASSURANCE'
  | 'VISITE_TECHNIQUE'
  | 'TAXE'
  | 'AUTORISATION'
  | 'DOCUMENT_DOUANIER'
  | 'CONTRAT'
  | 'PERMIS_CONDUIRE'
  | 'PIECE_IDENTITE'
  | 'VISITE_MEDICALE'
  | 'GARANT_PIECE_IDENTITE'
  | 'GARANT_PERMIS_CONDUIRE'
  | 'GARANT_ATTESTATION'
  | 'GARANT_JUSTIFICATIF'
  | 'CARTE_IDENTITE'
  | 'PASSEPORT'
  | 'CARTE_ELECTEUR'
  | 'CARTE_SEJOUR'
  | 'CARTE_CONSULAIRE'
  | 'CARTE_OPERATEUR_ECONOMIQUE'
  | 'RCCM'
  | 'ATTESTATION_NIF'
  | 'STATUTS'
  | 'PIECE_REPRESENTANT'
  | 'LETTRE_MANDAT'
  | 'AGREMENT'
  | 'ACCORD_SIEGE'
  | 'CASIER_JUDICIAIRE'
  | 'AUTRE';

export interface DocumentParc {
  id: number;
  proprietaireType: ProprietaireDocument;
  proprietaireId: number;
  proprietaireLibelle?: string;
  type: TypeDocument;
  typeLibelle: string;
  libelle: string;
  numero?: string;
  emetteur?: string;
  dateEmission?: string;
  dateExpiration?: string;
  joursAvantExpiration?: number;
  expire: boolean;
  cout?: number;
  fichierNom?: string;
  fichierType?: string;
  fichierTaille?: number;
  fichierDisponible: boolean;
  observations?: string;
}

export interface DocumentRequete {
  proprietaireType: ProprietaireDocument;
  proprietaireId: number;
  type: TypeDocument;
  libelle: string;
  numero?: string;
  emetteur?: string;
  dateEmission?: string | null;
  dateExpiration?: string | null;
  cout?: number | null;
  observations?: string;
}

export interface TableauBordParc {
  totalCamions: number;
  camionsDisponibles: number;
  camionsEnLocation: number;
  camionsEnMission: number;
  camionsEnMaintenance: number;
  camionsImmobilises: number;
  repartitionStatuts: Record<StatutCamion, number>;
  chauffeursActifs: number;
  affectationsEnCours: number;
  camionsSansChauffeur: number;
  documentsAExpirer: number;
  documentsExpires: number;
  permisAExpirer: number;
}

/**
 * Couleur de chaque statut, commune a la vue du parc et a la liste des camions.
 * Elle sert de legende visuelle : un meme statut porte partout la meme teinte.
 */
export const COULEURS_STATUT_CAMION: Record<StatutCamion, string> = {
  DISPONIBLE: '#1e874b',
  EN_MISSION: '#1565c0',
  EN_LIVRAISON: '#1565c0',
  EN_LOCATION: '#e07b00',
  EN_MAINTENANCE: '#8455c8',
  IMMOBILISE: '#c62828',
  ACCIDENTE: '#c62828',
  HORS_SERVICE: '#6b7684',
  VENDU: '#6b7684'
};

export const STATUTS_CAMION: { valeur: StatutCamion; libelle: string }[] = [
  { valeur: 'DISPONIBLE', libelle: 'Disponible' },
  { valeur: 'EN_LOCATION', libelle: 'En location' },
  { valeur: 'EN_MISSION', libelle: 'En mission' },
  { valeur: 'EN_LIVRAISON', libelle: 'En livraison' },
  { valeur: 'EN_MAINTENANCE', libelle: 'En maintenance' },
  { valeur: 'IMMOBILISE', libelle: 'Immobilise' },
  { valeur: 'ACCIDENTE', libelle: 'Accidente' },
  { valeur: 'HORS_SERVICE', libelle: 'Hors service' },
  { valeur: 'VENDU', libelle: 'Vendu' }
];

export const STATUTS_CHAUFFEUR: { valeur: StatutChauffeur; libelle: string }[] = [
  { valeur: 'ACTIF', libelle: 'Actif' },
  { valeur: 'EN_MISSION', libelle: 'En mission' },
  { valeur: 'EN_CONGE', libelle: 'En conge' },
  { valeur: 'SUSPENDU', libelle: 'Suspendu' },
  { valeur: 'INACTIF', libelle: 'Inactif' }
];

export const TYPES_CARBURANT: TypeCarburant[] = [
  'DIESEL',
  'ESSENCE',
  'GPL',
  'ELECTRIQUE',
  'HYBRIDE',
  'AUTRE'
];

export const TYPES_DOCUMENT: { valeur: TypeDocument; libelle: string }[] = [
  { valeur: 'CARTE_GRISE', libelle: 'Carte grise' },
  { valeur: 'ASSURANCE', libelle: 'Assurance' },
  { valeur: 'VISITE_TECHNIQUE', libelle: 'Visite technique' },
  { valeur: 'TAXE', libelle: 'Taxe' },
  { valeur: 'AUTORISATION', libelle: 'Autorisation de transport' },
  { valeur: 'DOCUMENT_DOUANIER', libelle: 'Document douanier' },
  { valeur: 'CONTRAT', libelle: 'Contrat' },
  { valeur: 'PERMIS_CONDUIRE', libelle: 'Permis de conduire' },
  { valeur: 'PIECE_IDENTITE', libelle: "Piece d'identite" },
  { valeur: 'VISITE_MEDICALE', libelle: 'Visite medicale' },
  { valeur: 'GARANT_PIECE_IDENTITE', libelle: "Piece d'identite du garant" },
  { valeur: 'GARANT_PERMIS_CONDUIRE', libelle: 'Permis de conduire du garant' },
  { valeur: 'GARANT_ATTESTATION', libelle: 'Attestation de garantie' },
  { valeur: 'GARANT_JUSTIFICATIF', libelle: 'Justificatif du garant' },
  { valeur: 'CARTE_IDENTITE', libelle: "Carte nationale d'identite" },
  { valeur: 'PASSEPORT', libelle: 'Passeport' },
  { valeur: 'CARTE_ELECTEUR', libelle: "Carte d'electeur" },
  { valeur: 'CARTE_SEJOUR', libelle: 'Carte de sejour' },
  { valeur: 'CARTE_CONSULAIRE', libelle: 'Carte consulaire' },
  { valeur: 'CARTE_OPERATEUR_ECONOMIQUE', libelle: "Carte d'operateur economique" },
  { valeur: 'RCCM', libelle: 'Extrait RCCM' },
  { valeur: 'ATTESTATION_NIF', libelle: 'Attestation NIF' },
  { valeur: 'STATUTS', libelle: 'Statuts' },
  { valeur: 'PIECE_REPRESENTANT', libelle: "Piece d'identite du representant" },
  { valeur: 'LETTRE_MANDAT', libelle: 'Bon de commande / lettre de mission' },
  { valeur: 'AGREMENT', libelle: 'Agrement' },
  { valeur: 'ACCORD_SIEGE', libelle: 'Accord de siege' },
  { valeur: 'CASIER_JUDICIAIRE', libelle: 'Casier judiciaire' },
  { valeur: 'AUTRE', libelle: 'Autre' }
];
