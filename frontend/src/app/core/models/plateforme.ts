/** Plateforme SaaS : modules, inscription et console de l'exploitant. */
import { CodeModule, Role } from './models';

export interface ModuleCatalogue {
  code: CodeModule;
  libelle: string;
  description: string;
  /** Faux tant que le module est en preparation : il est annonce mais non activable. */
  disponible: boolean;
  /** Active pour l'entreprise connectee ; toujours faux pour un visiteur. */
  actif: boolean;
  /** Type d'activite retenu par l'entreprise, pour un module qui se decline. */
  variante?: string | null;
  variantes: VarianteModule[];
}

/** Declinaison d'un module : le point de vente d'une boutique ou d'un restaurant. */
export interface VarianteModule {
  code: string;
  libelle: string;
  description: string;
}

/** Icone de chaque type d'activite dans les ecrans de choix. */
export const ICONES_VARIANTES: Record<string, string> = {
  BOUTIQUE: '🛍️',
  RESTAURATION: '🍽️',
  MATERIAUX: '🏬'
};

/** Presentation des modules dans l'interface : icone, page d'entree et fonctionnalites. */
export const PRESENTATION_MODULES: Record<CodeModule, { icone: string; accueil: string; fonctionnalites: string[] }> = {
  GESTION_PARC: {
    icone: '🚛',
    accueil: '/tableau-bord',
    fonctionnalites: [
      'Tableau de bord, indicateurs de direction et rentabilite par vehicule',
      'Parc de vehicules, affectations et documents avec echeances',
      'Maintenance : entretiens, pannes et atelier',
      'Carte GPS : positions et trajets du jour',
      'Chauffeurs, clients, contrats de location, missions et livraisons',
      'Recettes, depenses et carburant rattaches a chaque vehicule',
      'Facturation et reglements, rapports PDF'
    ]
  },
  POINT_DE_VENTE: {
    icone: '🧾',
    accueil: '/pdv/tableau-bord',
    fonctionnalites: [
      'Caisse, ouverture et fermeture de session, mouvements d\'especes',
      'Produits, categories, photos et codes-barres',
      'Stock : receptions, sorties, pertes, commandes fournisseurs et inventaire',
      'Historique des ventes, reimpression et annulations',
      'Tableau de bord : chiffre du jour, marge et meilleures ventes',
      'Rapports, exports et imports (Excel, PDF, CSV)'
    ]
  },
  MARKETPLACE: {
    icone: '🛒',
    accueil: '/marketplace/commandes',
    fonctionnalites: [
      'Boutique en ligne : vitrine, livraison, paiement et lien a partager',
      'Place de marche commune aux entreprises',
      'Publication de produits et de vehicules a louer',
      'Commandes payees au retrait, a la livraison ou par mobile money',
      'Demandes de location a accepter ou refuser',
      'Achat sans compte, avec un lien de suivi pour le client'
    ]
  },
  AGENCES: {
    icone: '🏦',
    accueil: '/agences/tableau-bord',
    fonctionnalites: [
      'Plusieurs agences, gerees chacune a part et centralisees chez l\'administrateur',
      'Mobile Money, transferts d\'argent, services financiers, Rapid Transfer et cartes prepayees',
      'Services, reseaux et operations parametrables, avec leur effet sur le cash et le virtuel',
      'Soldes cash et virtuels tires d\'un registre de mouvements que personne ne peut modifier',
      'Tresorerie disponible par agence et pour toute l\'entreprise',
      'Droits du superviseur et du caissier reglables, journal d\'audit'
    ]
  },
  PRESENCE: {
    icone: '🕘',
    accueil: '/presence/tableau-bord',
    fonctionnalites: [
      'Fiches des employes, PIN personnel, conversion d\'un compte utilisateur',
      'Pointage par code QR qui change toutes les 30 secondes, depuis le telephone ou une borne',
      'Position GPS controlee autour de chaque lieu de travail',
      'Retards, absents et ponctualite du jour, en direct',
      'Historique de chaque employe, consultable aussi par l\'employe avec son PIN'
    ]
  },
  EXAMEN: {
    icone: '📝',
    accueil: '/examen/tableau-bord',
    fonctionnalites: [
      'Plusieurs etablissements, annees scolaires en trimestres ou semestres, filieres, classes et matieres',
      'Profs avec leur domaine et leurs cours, eleves avec matricule et tiers-temps',
      'Tous types de questions : QCM, vrai/faux, reponse courte, nombre, appariement, ordre, texte a trous, redaction, fichier',
      'Passation sur PC ou telephone : plein ecran, sorties detectees, copier-coller bloque, filigrane au nom de l\'eleve',
      'Reponses gardees sur l\'appareil en cas de coupure et envoyees au retour du reseau',
      'Suivi en direct des copies, journal d\'incidents, deblocage et temps ajoute'
    ]
  },
  PAIE: {
    icone: '💼',
    accueil: '/paie/bulletins',
    fonctionnalites: [
      'Fiches du personnel : contrat, salaire de base, primes fixes, personnes a charge, numero CNSS',
      'Bulletins du mois prepares en un clic, primes et retenues du mois a ajouter',
      'CNSS et IRPP du Togo calcules, taux et bareme modifiables',
      'Absences et retards de la Presence proposes en retenue, a garder ou retirer',
      'Avances sur salaire retenues sur le mois choisi',
      'Validation, paiement des salaires (especes, virement, mobile money), bulletins imprimes',
      'Chaque employe relie a un compte lit ses propres bulletins'
    ]
  },
  COMPTABILITE: {
    icone: '📒',
    accueil: '/compta/ecritures',
    fonctionnalites: [
      'Plan comptable SYSCOHADA revise precharge, comptes a ajouter',
      'Ventes, achats, depenses, reglements et salaires passes en ecriture des leur validation',
      'Annulation d\'une operation : ecriture inverse passee toute seule',
      'Saisie des operations diverses, journaux, grand livre et balance',
      'Bilan et compte de resultat SYSCOHADA, en Excel ou PDF',
      'TVA collectee et deductible du mois, montant a payer',
      'Cloture des mois et rapprochement bancaire'
    ]
  },
  ECOLE: {
    icone: '🎓',
    accueil: '/ecole/tableau-de-bord',
    fonctionnalites: [
      'Inscriptions de l\'annee, frais et echeancier, remises, encaissements avec recu',
      'Impayes et relances des parents par WhatsApp',
      'Devoirs et compositions, saisie des notes au clavier, coefficients',
      'Bulletins avec moyennes, rangs et mentions, publies aux parents',
      'Appel par seance, absences et retards, sanctions',
      'Emploi du temps sans chevauchement de classe, de prof ou de salle',
      'Espace parent sur telephone : bulletins, absences, cahier de texte, paiement par mobile money',
      'Badges et pointage a l\'entree, retards calcules tout seuls',
      'Preinscription en ligne avec pieces jointes, reinscriptions de fin d\'annee en une fois',
      'Certificats et attestations numerotes, tableau de bord de la direction',
      'Cantine, transport et bibliotheque'
    ]
  },
  HOTEL: {
    icone: '🏨',
    accueil: '/hotel/tableau-de-bord',
    fonctionnalites: [
      'Types de chambre, prix de la nuit, du week-end et des saisons',
      'Planning des chambres, reservations a la reception',
      'Arrivee avec piece d\'identite, depart avec facture',
      'Note du sejour : extras, restaurant et vehicules mis sur la chambre (ou payes a part, au choix)',
      'Page de reservation en ligne, acompte par mobile money, confirmation WhatsApp',
      'Menage et maintenance : etat de chaque chambre, taches de la gouvernante',
      'Taux d\'occupation, prix moyen et revenu par chambre'
    ]
  }
};

/** Ce qu'ajoute chaque type d'activite aux fonctionnalites du module. */
export const FONCTIONNALITES_VARIANTES: Record<string, string[]> = {
  BOUTIQUE: ['Caisse rapide au comptoir : douchette, panier et recu'],
  RESTAURATION: [
    'Plan de salle, commandes par table et additions',
    'Ecrans de preparation en cuisine et au bar',
    'Commande des clients par code QR depuis leur table'
  ],
  ECOLE: ['Ecole, college, lycee : trimestres, compositions, moyennes et rangs, passage en classe superieure'],
  UNIVERSITE: ['Universite : semestres LMD, unites d\'enseignement, credits acquis et compensation'],
  MATERIAUX: [
    'Magasins et entrepots : stock par lieu, bons de retrait et transferts',
    'Comptes clients, pieces justificatives, vente a credit et acomptes',
    'Fournisseurs, dettes et avances fournisseurs',
    'Devis et facture A4 avec TVA',
    'Vente sous plusieurs unites : sac, tonne, botte, carton',
    'Reglages du credit par l\'administrateur'
  ]
};

/**
 * Profils admis dans chaque module, comme cote serveur : un caissier ne voit
 * pas le parc et un chauffeur ne voit pas la caisse.
 */
export const PROFILS_MODULES: Record<CodeModule, Role[]> = {
  GESTION_PARC: ['ADMIN', 'GESTIONNAIRE_PARC', 'CHAUFFEUR'],
  POINT_DE_VENTE: ['ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE'],
  MARKETPLACE: ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC'],
  AGENCES: ['ADMIN', 'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE'],
  PRESENCE: ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC', 'SUPERVISEUR_AGENCE'],
  EXAMEN: ['ADMIN', 'PROF', 'SURVEILLANT', 'CORRECTEUR'],
  PAIE: ['ADMIN', 'RESPONSABLE_RH'],
  COMPTABILITE: ['ADMIN', 'COMPTABLE'],
  ECOLE: ['ADMIN', 'PROF', 'SURVEILLANT', 'SECRETARIAT_ECOLE'],
  HOTEL: ['ADMIN', 'RECEPTIONNISTE', 'GOUVERNANTE']
};

export interface DemandeInscription {
  nomEntreprise: string;
  pays?: string;
  telephone?: string;
  nom: string;
  prenom?: string;
  email: string;
  motDePasse: string;
  modules: CodeModule[];
  variantes?: Partial<Record<CodeModule, string>>;
}

export type StatutEntreprise = 'ACTIVE' | 'SUSPENDUE';

export interface EntrepriseResume {
  id: number;
  nom: string;
  pays?: string;
  email?: string;
  telephone?: string;
  statut: StatutEntreprise;
  statutLibelle: string;
  creeLe?: string;
  nombreUtilisateurs: number;
  modules: CodeModule[];
  /** Module Agences : plusieurs agences autorisees (une seule par defaut). */
  agencesMultiples?: boolean;
}

export interface StatistiquesPlateforme {
  entreprises: number;
  entreprisesActives: number;
  utilisateurs: number;
  activationsParModule: Record<CodeModule, number>;
}
