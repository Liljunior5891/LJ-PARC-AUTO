import { CodeModule, Role } from '../core/models/models';

export interface EntreeMenu {
  libelle: string;
  /** Page ouverte ; absente pour un groupe, qui deplie ses sous-menus. */
  route?: string;
  /** Visible seulement quand l'entreprise a un entrepot. */
  avecLieux?: boolean;
  /** Option du point de vente a activer dans ses reglages pour voir l'entree. */
  option?: 'associes' | 'circuit' | 'validation' | 'reserve';
  /** Profils autorises ; absent, l'entree est visible de tous. */
  roles?: Role[];
  /** Entree cachee aux comptes qui ont l'un de ces profils (ils la trouvent ailleurs dans le menu). */
  sansRoles?: Role[];
  /** Module dont depend l'entree ; absent, elle fait partie du socle commun. */
  module?: CodeModule;
  /** Type(s) d'activite du point de vente exige(s) (les tables n'existent qu'en restauration). */
  variante?: string | string[];
  /** Masquee si l'entreprise a l'un de ces modules (ses ecrans y sont deja integres). */
  sansModules?: CodeModule[];
  /** Visible seulement si l'entreprise a aussi tous ces modules. */
  avecModules?: CodeModule[];
  /** Visible seulement si l'entreprise a aussi au moins l'un de ces modules. */
  avecUnDesModules?: CodeModule[];
  /** Seulement sur le service en ligne (absente d'une installation privee chez un client). */
  serviceEnLigne?: boolean;
  /** Sous-menus d'un groupe (Stock, Caisse), affiches sur une seconde rangee. */
  enfants?: EntreeMenu[];
}

export interface Onglet {
  id: string;
  libelle: string;
  entrees: EntreeMenu[];
  /** Routes de detail rattachees a l'onglet sans figurer dans son panneau. */
  autresRoutes?: string[];
  /** Module dont depend l'onglet entier. */
  module?: CodeModule;
  /** Masque si l'entreprise a l'un de ces modules (ses ecrans y sont deja integres). */
  sansModules?: CodeModule[];
}

/**
 * Menu du chapitre 37 pour le module Gestion de parc, puis le socle commun
 * a tous les modules. Les onglets d'un module non active disparaissent.
 */
export const MENU: Onglet[] = [
  {
    // Un seul grand menu par module : ses rubriques se deplient sur la seconde rangee.
    id: 'parc', module: 'GESTION_PARC', libelle: 'Parc automobile',
    autresRoutes: ['/camions', '/missions', '/livraisons'],
    entrees: [
      { libelle: 'Mes missions', route: '/missions', roles: ['CHAUFFEUR'] },
      {
        libelle: 'Accueil', roles: ['ADMIN', 'GESTIONNAIRE_PARC'],
        enfants: [
          { libelle: 'Tableau de bord', route: '/tableau-bord' },
          { libelle: 'Direction', route: '/direction' },
          { libelle: 'Rentabilite', route: '/rentabilite' }
        ]
      },
      {
        libelle: 'Parc', roles: ['ADMIN', 'GESTIONNAIRE_PARC'],
        enfants: [
          { libelle: 'Vue du parc', route: '/vue-parc' },
          { libelle: 'Affectations', route: '/affectations' },
          { libelle: 'Documents', route: '/documents' },
          { libelle: 'Maintenance', route: '/maintenance' },
          { libelle: 'Carte du parc', route: '/gps' }
        ]
      },
      {
        libelle: 'Exploitation', roles: ['ADMIN', 'GESTIONNAIRE_PARC'],
        enfants: [
          { libelle: 'Chauffeurs', route: '/chauffeurs' },
          { libelle: 'Clients', route: '/clients' }
        ]
      },
      {
        libelle: 'Finances', roles: ['ADMIN', 'GESTIONNAIRE_PARC'],
        enfants: [
          { libelle: 'Recettes', route: '/recettes' },
          { libelle: 'Depenses', route: '/depenses' },
          { libelle: 'Fournisseurs', route: '/fournisseurs-parc' },
          { libelle: 'Facturation', route: '/facturation' }
        ]
      },
      { libelle: 'Rapports', route: '/rapports', roles: ['ADMIN', 'GESTIONNAIRE_PARC'] }
    ]
  },
  {
    // Le personnel de salle et de cuisine va droit a son ecran ; le gerant
    // et l'administrateur pilotent : tableau de bord, ventes, stock, caisse.
    id: 'pdv', libelle: 'Point de vente', module: 'POINT_DE_VENTE',
    autresRoutes: ['/pdv/commandes', '/pdv/salle', '/pdv/comptoir', '/pdv/caisse', '/pdv/cuisine'],
    entrees: [
      { libelle: 'Plan de salle', route: '/pdv/salle', roles: ['CAISSIER', 'SERVEUR'], variante: 'RESTAURATION' },
      { libelle: 'Ecran de preparation', route: '/pdv/cuisine', roles: ['PREPARATEUR'], variante: 'RESTAURATION' },
      { libelle: 'Caisse', route: '/pdv/caisse', roles: ['CAISSIER', 'SERVEUR'], variante: ['BOUTIQUE', 'MATERIAUX'] },
      { libelle: 'Caisse', route: '/pdv/comptoir', roles: ['CAISSIER', 'SERVEUR'], variante: 'RESTAURATION' },
      { libelle: 'Tableau de bord', route: '/pdv/tableau-bord', roles: ['ADMIN', 'GERANT'] },
      { libelle: 'Ventes', route: '/pdv/ventes', roles: ['CAISSIER', 'SERVEUR'], sansRoles: ['ADMIN', 'GERANT'] },
      {
        libelle: 'Ventes', roles: ['ADMIN', 'GERANT'],
        enfants: [
          { libelle: 'Ventes', route: '/pdv/ventes' },
          { libelle: 'Retours et echanges', route: '/pdv/retours', variante: 'MATERIAUX' },
          { libelle: 'Ventes hors ligne', route: '/pdv/hors-ligne' }
        ]
      },
      { libelle: 'Reste a livrer', route: '/pdv/livraisons', roles: ['CAISSIER'], variante: 'MATERIAUX' },
      { libelle: 'Retours et echanges', route: '/pdv/retours', roles: ['CAISSIER'], variante: 'MATERIAUX' },
      { libelle: 'Bons de retrait', route: '/pdv/retraits', roles: ['MAGASINIER'], variante: 'MATERIAUX' },
      { libelle: 'Transferts', route: '/pdv/transferts', roles: ['MAGASINIER'], variante: 'MATERIAUX' },
      { libelle: 'Stock par lieu', route: '/pdv/stock-lieu', roles: ['MAGASINIER'], variante: 'MATERIAUX' },
      {
        // Quincaillerie et materiaux : comptes clients, credit et devis.
        libelle: 'Clients', roles: ['ADMIN', 'GERANT'], variante: 'MATERIAUX',
        enfants: [
          { libelle: 'Clients', route: '/pdv/clients' },
          { libelle: 'Reste a livrer', route: '/pdv/livraisons' },
          { libelle: 'Devis', route: '/pdv/devis' }
        ]
      },
      {
        libelle: 'Stock', roles: ['ADMIN', 'GERANT'],
        enfants: [
          { libelle: 'Produits', route: '/pdv/articles' },
          { libelle: 'Categories', route: '/pdv/categories' },
          { libelle: 'Options des plats', route: '/pdv/options-plats', variante: 'RESTAURATION' },
          { libelle: 'Inventaire', route: '/pdv/inventaire' },
          // Quincaillerie : magasins, entrepots, retraits et transferts (sans entrepot, seul le premier apparait).
          { libelle: 'Magasins et entrepots', route: '/pdv/lieux', variante: 'MATERIAUX' },
          { libelle: 'Stock par lieu', route: '/pdv/stock-lieu', variante: 'MATERIAUX', avecLieux: true },
          { libelle: 'Bons de retrait', route: '/pdv/retraits', variante: 'MATERIAUX', avecLieux: true },
          { libelle: 'Transferts', route: '/pdv/transferts', variante: 'MATERIAUX', avecLieux: true }
        ]
      },
      {
        // Toutes les variantes : fournisseurs et leurs dettes, depenses et benefice net.
        libelle: 'Achats et depenses', roles: ['ADMIN', 'GERANT'],
        enfants: [
          { libelle: 'Fournisseurs', route: '/pdv/fournisseurs' },
          { libelle: 'Reapprovisionnement', route: '/pdv/stock' },
          { libelle: 'Depenses', route: '/pdv/depenses' },
          { libelle: 'Depenses de caisse a valider', route: '/pdv/validations-caisse', option: 'validation' }
        ]
      },
      {
        libelle: 'Caisse', roles: ['ADMIN', 'GERANT'], variante: ['BOUTIQUE', 'MATERIAUX'],
        enfants: [
          { libelle: 'Caisses', route: '/pdv/caisses' },
          { libelle: 'Vente au comptoir', route: '/pdv/caisse' }
        ]
      },
      {
        libelle: 'Caisse', roles: ['ADMIN', 'GERANT'], variante: 'RESTAURATION',
        enfants: [
          { libelle: 'Caisses', route: '/pdv/caisses' },
          { libelle: 'Postes et imprimantes', route: '/pdv/ecrans', variante: 'RESTAURATION' },
          { libelle: 'Salle et tables', route: '/pdv/plan-salle', variante: 'RESTAURATION' },
          { libelle: 'Codes QR', route: '/pdv/codes-qr', variante: 'RESTAURATION' }
        ]
      },
      // Un associe sans profil de gestion : son tableau de bord, puis son compte (versements, produits finances) et le fonds.
      { libelle: 'Tableau de bord', route: '/pdv/tableau-associe', roles: ['ASSOCIE'], sansRoles: ['ADMIN', 'GERANT'], option: 'associes' },
      {
        libelle: 'Mon compte', roles: ['ASSOCIE'], sansRoles: ['ADMIN', 'GERANT'], option: 'associes',
        enfants: [
          { libelle: 'Mon compte', route: '/pdv/mon-compte' },
          { libelle: 'Fonds de reserve', route: '/pdv/fonds-associe' }
        ]
      },
      {
        // Argent de l'entreprise hors caisse : coffre, fonds de reserve, associes (selon les options activees).
        libelle: 'Tresorerie', roles: ['ADMIN', 'GERANT'],
        enfants: [
          // Apports (administrateur) et fonds de reserve (option) : un seul ecran a onglets.
          { libelle: 'Fonds', route: '/pdv/fonds', roles: ['ADMIN'] },
          { libelle: 'Fonds', route: '/pdv/fonds', roles: ['GERANT'], sansRoles: ['ADMIN'], option: 'reserve' },
          { libelle: 'Remises et coffre', route: '/pdv/tresorerie', option: 'circuit' },
          { libelle: 'Benefices associes', route: '/pdv/benefices', roles: ['ADMIN'], option: 'associes' },
          { libelle: 'Produits finances', route: '/pdv/produits-finances', option: 'associes' },
          { libelle: 'Versements aux associes', route: '/pdv/versements-associes', option: 'associes' },
          // Gerant ou administrateur qui est aussi associe : son propre compte.
          { libelle: 'Mon compte d\'associe', route: '/pdv/mon-compte', roles: ['ASSOCIE'], option: 'associes' }
        ]
      },
      { libelle: 'Rapports', route: '/pdv/rapports', roles: ['ADMIN', 'GERANT'] },
      { libelle: 'Reglages', route: '/pdv/reglages', roles: ['ADMIN'] }
    ]
  },
  {
    // Gestion de presence : pointage des employes par code QR et PIN.
    id: 'presence', libelle: 'Presence', module: 'PRESENCE',
    entrees: [
      { libelle: 'Presences du jour', route: '/presence/tableau-bord' },
      { libelle: 'Employes', route: '/presence/employes' },
      { libelle: 'Congés et permissions', route: '/presence/conges' },
      { libelle: 'Rapports', route: '/presence/rapports' },
      { libelle: 'Lieux et bornes', route: '/presence/lieux' },
      { libelle: 'Horaire et jours fériés', route: '/presence/reglages', roles: ['ADMIN'] }
    ]
  },
  {
    // Paie et RH : personnel, bulletins du mois, avances et reglages.
    id: 'paie', libelle: 'Paie et RH', module: 'PAIE',
    entrees: [
      { libelle: 'Bulletins du mois', route: '/paie/bulletins' },
      { libelle: 'Personnel', route: '/paie/employes' },
      { libelle: 'Avances sur salaire', route: '/paie/avances' },
      { libelle: 'Cotisations et impot', route: '/paie/reglages' }
    ]
  },
  {
    // Comptabilite SYSCOHADA : ecritures des modules, etats, TVA et cloture.
    id: 'compta', libelle: 'Comptabilité', module: 'COMPTABILITE',
    entrees: [
      { libelle: 'Écritures', route: '/compta/ecritures' },
      { libelle: 'Grand livre et balance', route: '/compta/grand-livre' },
      { libelle: 'Bilan et résultat', route: '/compta/etats' },
      { libelle: 'TVA', route: '/compta/tva' },
      { libelle: 'Rapprochement bancaire', route: '/compta/rapprochement' },
      { libelle: 'Clôture des mois', route: '/compta/cloture' },
      { libelle: 'Plan comptable', route: '/compta/plan' }
    ]
  },
  {
    // Ecole et universite : scolarite, notes et bulletins, vie scolaire, emploi du temps, parents.
    id: 'ecole', libelle: 'École', module: 'ECOLE',
    entrees: [
      { libelle: 'Tableau de bord', route: '/ecole/tableau-de-bord', roles: ['ADMIN'] },
      {
        libelle: 'Scolarité', roles: ['ADMIN', 'SECRETARIAT_ECOLE'],
        enfants: [
          { libelle: 'Préinscriptions en ligne', route: '/ecole/preinscriptions' },
          { libelle: 'Inscriptions et paiements', route: '/ecole/inscriptions' },
          { libelle: 'Encaissements', route: '/ecole/encaissements' },
          { libelle: 'Frais de scolarité', route: '/ecole/frais' },
          { libelle: 'Cantine et transport', route: '/ecole/services' },
          { libelle: 'Certificats et attestations', route: '/ecole/certificats' },
          { libelle: 'Fin d\'année', route: '/ecole/fin-annee', roles: ['ADMIN'] },
          { libelle: 'Reversements', route: '/ecole/reversements', roles: ['ADMIN'] }
        ]
      },
      { libelle: 'Notes', route: '/ecole/notes', roles: ['ADMIN', 'PROF'] },
      { libelle: 'Bulletins', route: '/ecole/bulletins', roles: ['ADMIN', 'PROF'] },
      {
        libelle: 'Vie scolaire',
        enfants: [
          { libelle: 'Pointage par badge', route: '/ecole/pointage', roles: ['ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT'] },
          { libelle: 'Appel et absences', route: '/ecole/appel' },
          { libelle: 'Cahier de texte', route: '/ecole/cahier-de-texte' },
          { libelle: 'Discipline', route: '/ecole/discipline' },
          { libelle: 'Bibliothèque', route: '/ecole/bibliotheque', roles: ['ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT'] }
        ]
      },
      { libelle: 'Emploi du temps', route: '/ecole/emploi-du-temps' },
      { libelle: 'Badges', route: '/ecole/badges', roles: ['ADMIN', 'SECRETARIAT_ECOLE'] },
      { libelle: 'Espace parent', route: '/ecole/parents', roles: ['ADMIN', 'SECRETARIAT_ECOLE'] },
      {
        libelle: 'Établissement', roles: ['ADMIN', 'SECRETARIAT_ECOLE'],
        enfants: [
          { libelle: 'Élèves', route: '/ecole/eleves', roles: ['ADMIN'] },
          { libelle: 'Professeurs', route: '/ecole/profs', roles: ['ADMIN'] },
          { libelle: 'Établissements et classes', route: '/ecole/structure', roles: ['ADMIN'] },
          { libelle: 'Réglages', route: '/ecole/reglages', roles: ['ADMIN'] }
        ]
      }
    ]
  },
  {
    // Hotellerie : reception, planning, menage, configuration.
    id: 'hotel', libelle: 'Hôtel', module: 'HOTEL',
    entrees: [
      { libelle: 'Tableau de bord', route: '/hotel/tableau-de-bord', roles: ['ADMIN', 'RECEPTIONNISTE'] },
      { libelle: 'Vue de l\'hôtel', route: '/hotel/reception', roles: ['ADMIN', 'RECEPTIONNISTE'] },
      { libelle: 'Planning', route: '/hotel/planning', roles: ['ADMIN', 'RECEPTIONNISTE'] },
      { libelle: 'Réservations et séjours', route: '/hotel/reservations', roles: ['ADMIN', 'RECEPTIONNISTE'] },
      { libelle: 'Encaissements', route: '/hotel/encaissements', roles: ['ADMIN', 'RECEPTIONNISTE'] },
      { libelle: 'Ménage et maintenance', route: '/hotel/menage' },
      {
        libelle: 'Chambres et tarifs', roles: ['ADMIN'],
        enfants: [
          { libelle: 'Types et prix', route: '/hotel/chambres-tarifs/types' },
          { libelle: 'Chambres', route: '/hotel/chambres-tarifs/chambres' },
          { libelle: 'Saisons', route: '/hotel/chambres-tarifs/saisons' },
          { libelle: 'Prestations', route: '/hotel/chambres-tarifs/prestations' }
        ]
      },
      { libelle: 'Reversements', route: '/hotel/reversements', roles: ['ADMIN'] },
      { libelle: 'Réglages', route: '/hotel/reglages', roles: ['ADMIN'] }
    ]
  },
  {
    // Nova Examen : examens en ligne surveilles.
    id: 'examen', libelle: 'Examen', module: 'EXAMEN',
    entrees: [
      { libelle: 'Tableau de bord', route: '/examen/tableau-bord' },
      { libelle: 'Examens', route: '/examen/examens' },
      { libelle: 'Bulletins', route: '/examen/bulletins', roles: ['ADMIN', 'PROF'] },
      { libelle: 'Eleves', route: '/examen/eleves', roles: ['ADMIN', 'PROF'] },
      { libelle: 'Professeurs', route: '/examen/profs', roles: ['ADMIN'] },
      { libelle: 'Etablissements', route: '/examen/structure', roles: ['ADMIN'] }
    ]
  },
  {
    // Agences multiservices : soldes centralises, agences, catalogue et reglages.
    id: 'agences', libelle: 'Agences', module: 'AGENCES',
    entrees: [
      { libelle: 'Tableau de bord', route: '/agences/tableau-bord' },
      { libelle: 'Transactions', route: '/agences/transactions' },
      {
        libelle: 'Agence', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'],
        enfants: [
          { libelle: 'Agences', route: '/agences/agences', roles: ['ADMIN'] },
          { libelle: 'Caisses des caissiers', route: '/agences/caisses', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Cloture de caisse', route: '/agences/cloture' },
          { libelle: 'Operations hors ligne', route: '/agences/hors-ligne', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] }
        ]
      },
      {
        libelle: 'Finance', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'],
        enfants: [
          { libelle: 'Mouvements', route: '/agences/mouvements', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Credits et dettes', route: '/agences/credits', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Fonds et capitaux', route: '/agences/fonds', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Soldes et tresorerie', route: '/agences/soldes', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Rapprochement', route: '/agences/rapprochement', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] }
        ]
      },
      { libelle: 'Cartes prepayees', route: '/agences/cartes' },
      { libelle: 'Depenses', route: '/agences/depenses' },
      { libelle: 'Rapports', route: '/agences/rapports', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
      {
        libelle: 'Reglages', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'],
        enfants: [
          { libelle: 'Baremes de commission', route: '/agences/baremes', roles: ['ADMIN', 'SUPERVISEUR_AGENCE'] },
          { libelle: 'Services et commissions', route: '/agences/services', roles: ['ADMIN'] },
          { libelle: 'Reglage des droits', route: '/agences/reglages', roles: ['ADMIN'] }
        ]
      }
    ]
  },
  {
    // Marketplace : toujours son propre grand menu, quels que soient les autres modules.
    id: 'marketplace', libelle: 'Marketplace', module: 'MARKETPLACE',
    entrees: [
      { libelle: 'Commandes', route: '/marketplace/commandes', roles: ['ADMIN', 'GERANT'] },
      { libelle: 'Demandes de location', route: '/marketplace/locations', roles: ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC'] },
      { libelle: 'Offres', route: '/marketplace/offres', roles: ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC'] },
      { libelle: 'Ma boutique', route: '/marketplace/boutique', roles: ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC'] },
      { libelle: 'Reversements', route: '/reversements', roles: ['ADMIN'] }
    ]
  },
  {
    id: 'administration', libelle: 'Administration',
    entrees: [
      { libelle: 'Modules', route: '/modules', roles: ['ADMIN'] },
      { libelle: 'Utilisateurs', route: '/utilisateurs', roles: ['ADMIN'] },
      { libelle: 'Parametrage', route: '/parametrage', roles: ['ADMIN'] },
      { libelle: 'Notifications', route: '/notifications', roles: ['ADMIN'] },
      { libelle: 'Mon abonnement', route: '/abonnement', roles: ['ADMIN'], serviceEnLigne: true },
      { libelle: 'Journal d\'audit', route: '/journal-audit', roles: ['ADMIN'] }
    ]
  }
];

/** L'exploitant de la plateforme n'a que sa console : il ne travaille dans aucune entreprise. */
export const MENU_PLATEFORME: Onglet[] = [
  {
    id: 'plateforme-bord', libelle: 'Tableau de bord',
    entrees: [
      { libelle: 'Vue d\'ensemble', route: '/plateforme/tableau-bord' }
    ]
  },
  {
    id: 'plateforme-entreprises', libelle: 'Entreprises',
    entrees: [
      { libelle: 'Entreprises', route: '/plateforme/entreprises' },
      { libelle: 'Utilisateurs', route: '/plateforme/utilisateurs' }
    ]
  },
  {
    id: 'plateforme-abonnements', libelle: 'Abonnements',
    entrees: [
      { libelle: 'Paiements', route: '/plateforme/abonnements/paiements' },
      { libelle: 'Echeances', route: '/plateforme/abonnements/echeances' },
      { libelle: 'Formules', route: '/plateforme/abonnements/formules' },
      { libelle: 'Reglages', route: '/plateforme/abonnements/reglages' }
    ]
  },
  {
    id: 'plateforme-reversements', libelle: 'Marketplace',
    entrees: [
      { libelle: 'Reversements', route: '/plateforme/reversements' }
    ]
  },
  {
    id: 'plateforme-journal', libelle: "Journal d'audit",
    entrees: [
      { libelle: 'Journal general', route: '/plateforme/journal' },
      { libelle: 'Notifications', route: '/plateforme/notifications' },
      { libelle: 'WhatsApp (WAHA)', route: '/plateforme/whatsapp' }
    ]
  },
  {
    id: 'plateforme-maintenance', libelle: 'Maintenance',
    entrees: [
      { libelle: 'Maintenances', route: '/plateforme/maintenance/maintenances' },
      { libelle: 'Versions', route: '/plateforme/maintenance/versions' }
    ]
  },
  {
    id: 'plateforme-parametrage', libelle: 'Parametrage',
    entrees: [
      { libelle: 'Inscription', route: '/plateforme/parametrage' },
      { libelle: 'Décors de fête', route: '/plateforme/fetes' }
    ]
  }
];
