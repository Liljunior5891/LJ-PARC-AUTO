import { MotifsFete } from '../shared/fete/motifs-fete';
import { Component, DestroyRef, ElementRef, afterNextRender, computed, effect, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService } from '../core/auth/auth.service';
import { SocieteService } from '../core/services/societe.service';
import { ClocheNotifications } from '../shared/cloche-notifications';
import { IconeDemandesEnLigne } from '../shared/icone-demandes-en-ligne';
import { VerrouService } from '../core/services/verrou.service';
import { ReglagesAgencesService } from '../core/services/reglages-agences.service';
import { VerrouCaisse } from './verrou-caisse';
import { EtatHorsLigneAgences } from './etat-hors-ligne-agences';
import { BonsAImprimer } from './bons-a-imprimer';
import { SansCaisse } from './sans-caisse';
import { PdvService } from '../core/services/pdv.service';
import { AffichageCaisseService, ecranDeCaisse } from '../core/services/affichage-caisse.service';
import { NotificationsPdv } from './notifications-pdv';
import { AlertesPdv } from './alertes-pdv';
import { PanneauCompte } from './panneau-compte';
import { activerDefilementTableaux } from '../shared/defilement-tableaux';
import { CodeModule, Role } from '../core/models/models';
import { LieuxService } from '../core/services/lieux.service';
import { OptionsPdvService } from '../core/services/options-pdv.service';
import { environment } from '../../environments/environment';
import { BandeauAbonnement } from '../shared/bandeau-abonnement';
import { BandeauMaintenance } from '../shared/bandeau-maintenance';
import { InstallationService } from '../core/services/installation.service';

interface EntreeMenu {
  libelle: string;
  /** Page ouverte ; absente pour un groupe, qui deplie ses sous-menus. */
  route?: string;
  /** Ligne d'explication affichee sous le libelle, dans le panneau de l'onglet. */
  /** Explication montree au caissier d'agence seul (ni administrateur ni superviseur), quand elle differe. */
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

interface Onglet {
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

import { InstallationPriveeService } from '../core/services/installation-privee.service';
@Component({
  selector: 'app-shell',
  host: { '(document:click)': 'clicDocument($event)' },
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ClocheNotifications, EtatHorsLigneAgences, IconeDemandesEnLigne, VerrouCaisse, SansCaisse, NotificationsPdv, AlertesPdv, PanneauCompte, BonsAImprimer, MotifsFete, BandeauAbonnement, BandeauMaintenance],
  templateUrl: './shell.html',
  styleUrl: './shell.scss'
})
export class Shell {
  private readonly auth = inject(AuthService);
  private readonly societeService = inject(SocieteService);
  private readonly router = inject(Router);
  private readonly lieux = inject(LieuxService);
  private readonly optionsPdv = inject(OptionsPdvService);
  private readonly installationPrivee = inject(InstallationPriveeService);

  readonly nomPlateforme = environment.nomPlateforme;
  readonly estSuperAdmin = this.auth.estSuperAdmin();
  /** Assistance du super-administrateur dans une entreprise (bandeau et sortie). */
  readonly assistance = this.auth.assistance;

  quitterAssistance(): void {
    this.auth.quitterAssistance();
  }

  /**
   * Poste de travail (caissier, serveur, cuisinier) : son seul ecran, sous une
   * barre fine, sans le menu de l'application.
   */
  readonly estPoste = this.auth.estPoste();
  /** Le caissier et le serveur levent le verrou de leur ecran avec leur code PIN. */
  readonly avecVerrou = this.estPoste && this.auth.aRole('CAISSIER', 'SERVEUR');
  /** Le caissier d'agence aussi : verrou apres quelques minutes sans geste, leve par son code PIN. */
  /** Pastille du travail hors ligne des agences (caissiers et superviseurs). */
  readonly agencesHorsLigne = !this.estPoste && this.auth.peutUtiliser('AGENCES')
    && this.auth.aRole('CAISSIER_AGENCE', 'SUPERVISEUR_AGENCE', 'ADMIN');
  readonly verrouAgence = !this.estPoste && this.auth.peutUtiliser('AGENCES') && this.auth.aRole('CAISSIER_AGENCE')
    && !this.auth.aRole('ADMIN', 'SUPERVISEUR_AGENCE');
  /** Sons et messages du point de vente : commandes a valider, bons, plats prets, caisse ouverte. */
  readonly notificationsPdv = this.auth.peutUtiliser('POINT_DE_VENTE')
    && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE');
  readonly verrou = inject(VerrouService);
  readonly pleinEcran = signal(false);

  /** Poste de caisse sans caisse affectee : un ecran plein remplace celui de la caisse. */
  private readonly posteCaissier = this.estPoste && this.auth.aRole('CAISSIER');
  private readonly pdv = inject(PdvService);
  readonly sansCaisse = signal(false);
  readonly verificationCaisse = signal(false);

  verifierCaisse(): void {
    if (!this.posteCaissier || this.verificationCaisse()) {
      return;
    }
    this.verificationCaisse.set(true);
    this.pdv.caissesDisponibles().subscribe({
      next: (caisses) => {
        this.verificationCaisse.set(false);
        this.sansCaisse.set(caisses.length === 0);
      },
      error: () => this.verificationCaisse.set(false)
    });
  }

  /** Les alertes de la cloche viennent du parc : seuls ses profils les recoivent. */
  /** Gestion de parc avec Marketplace : icone des demandes de location en ligne, a cote de la cloche. */
  readonly demandesEnLigneVisibles = computed(() => {
    this.utilisateur();
    return !this.estSuperAdmin && this.auth.aModule('GESTION_PARC') && this.auth.peutUtiliser('MARKETPLACE');
  });

  readonly clocheVisible = computed(() => {
    this.utilisateur();
    return this.auth.aModule('GESTION_PARC') && this.auth.aRole('ADMIN', 'GESTIONNAIRE_PARC');
  });

  /** Nom et logo parametres, affiches en tete de page. */
  readonly societe = this.societeService.identite;

  readonly utilisateur = this.auth.utilisateur;
  /** Le panneau sous les onglets peut etre replie pour gagner de la hauteur. */
  /** Telephone ou petite tablette : le menu reste replie et se referme apres chaque page choisie. */
  private readonly petitEcran = window.matchMedia('(max-width: 900px)');
  readonly panneauOuvert = signal(!this.petitEcran.matches);

  /** Deux lettres du nom, a defaut de photo de profil. */
  readonly initiales = computed(() =>
    (this.utilisateur()?.nomComplet ?? '')
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((mot) => mot[0].toUpperCase())
      .join('')
  );

  /** Destination du logo : l'accueil du profil connecte. */
  readonly accueil = computed(() => {
    this.utilisateur();
    return this.auth.pageAccueil();
  });

  /**
   * Menu du chapitre 37 pour le module Gestion de parc, puis le socle commun
   * a tous les modules. Les onglets d'un module non active disparaissent.
   */
  private readonly menu: Onglet[] = [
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
  private readonly menuPlateforme: Onglet[] = [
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

  /**
   * Onglets reduits aux modules actives et aux entrees que le profil a le droit
   * d'ouvrir. Calcules a partir de la session, ils suivent une activation de module.
   */
  readonly onglets = computed<Onglet[]>(() => {
    this.utilisateur();
    if (this.estSuperAdmin) {
      return this.menuPlateforme;
    }
    const lieuxActifs = this.lieux.actif();
    const optionsActives = { associes: this.optionsPdv.associesActif(), circuit: this.optionsPdv.circuitActif(),
      // Les depenses du gerant payees par le fonds de reserve passent aussi par l'ecran des validations.
      validation: this.optionsPdv.validationDepensesActive() || this.optionsPdv.fondsReserveActif(),
      reserve: this.optionsPdv.fondsReserveActif() };
    // Variantes du point de vente et de l'ecole : leurs codes ne se recoupent pas.
    const variantes = [this.auth.variante('POINT_DE_VENTE') ?? '', this.auth.variante('ECOLE') ?? 'ECOLE'];
    const privee = this.installationPrivee.privee();
    const autorise = (e: { roles?: Role[]; sansRoles?: Role[]; module?: CodeModule; variante?: string | string[]; sansModules?: CodeModule[];
                           avecModules?: CodeModule[]; avecUnDesModules?: CodeModule[]; avecLieux?: boolean;
                           option?: 'associes' | 'circuit' | 'validation' | 'reserve'; serviceEnLigne?: boolean }) =>
      (!e.serviceEnLigne || !privee) &&
      (!e.avecLieux || lieuxActifs) &&
      (!e.option || optionsActives[e.option]) &&
      (!e.roles || this.auth.aRole(...e.roles)) &&
      (!e.sansRoles || !this.auth.aRole(...e.sansRoles)) &&
      (!e.sansModules || !e.sansModules.some((m) => this.auth.aModule(m))) &&
      (!e.avecModules || e.avecModules.every((m) => this.auth.aModule(m))) &&
      (!e.avecUnDesModules || e.avecUnDesModules.some((m) => this.auth.aModule(m))) &&
      (!e.module || this.auth.peutUtiliser(e.module)) &&
      (!e.variante || variantes.some((v) => (Array.isArray(e.variante) ? e.variante.includes(v) : e.variante === v)));
    const filtrer = (entrees: EntreeMenu[]): EntreeMenu[] =>
      entrees
        .filter(autorise)
        .map((e) => (e.enfants ? { ...e, enfants: e.enfants.filter(autorise) } : e))
        .filter((e) => !e.enfants || e.enfants.length > 0);
    return this.menu
      .filter(autorise)
      .map((onglet) => ({ ...onglet, entrees: filtrer(onglet.entrees) }))
      .filter((onglet) => onglet.entrees.length > 0);
  });

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((evenement) => evenement instanceof NavigationEnd),
      map((evenement) => evenement.urlAfterRedirects)
    ),
    { initialValue: this.router.url }
  );

  /** Menu replie et theme de l'ecran de caisse, retenus sur ce poste. */
  readonly affichageCaisse = inject(AffichageCaisseService);
  /** Ecran de caisse de la boutique affiche. */
  readonly surCaisse = computed(() => this.url().split(/[?#]/)[0] === '/pdv/caisse');
  /** Barre fine au lieu du grand menu : toujours pour un poste, sur la caisse en mode caisse pour les autres. */
  readonly barreFine = computed(() => this.estPoste || (this.surCaisse() && this.affichageCaisse.compacte()));

  private correspond(route: string | undefined): boolean {
    const url = this.url();
    return !!route && (url === route || url.startsWith(route + '/') || url.startsWith(route + '?'));
  }

  /** Onglet de la page affichee. */
  private readonly ongletDeLaPage = computed(() => {
    this.url();
    return this.onglets().find((onglet) =>
      [
        ...onglet.entrees.flatMap((entree) => [entree.route, ...(entree.enfants ?? []).map((e) => e.route)]),
        ...(onglet.autresRoutes ?? [])
      ].some((route) => this.correspond(route))
    ) ?? this.onglets()[0];
  });

  /** Groupe deplie au clic ; une navigation le remet sur celui de la page. */
  private readonly groupeChoisi = signal<string | null>(null);

  /** Groupe dont les sous-menus s'affichent : celui choisi, sinon celui de la page ouverte. */
  readonly groupeOuvert = computed<EntreeMenu | null>(() => {
    const groupes = (this.ongletOuvert()?.entrees ?? []).filter((e) => e.enfants);
    return groupes.find((g) => g.libelle === this.groupeChoisi())
      ?? groupes.find((g) => this.groupeActif(g))
      ?? null;
  });

  /** Un groupe est actif quand la page ouverte est l'un de ses sous-menus. */
  groupeActif(groupe: EntreeMenu): boolean {
    return (groupe.enfants ?? []).some((e) => this.correspond(e.route));
  }

  /**
   * Un groupe dont aucune page n'est ouverte s'ouvre sur son premier sous-menu ;
   * celui de la page en cours se replie ou se deplie seulement.
   */
  basculerGroupe(groupe: EntreeMenu): void {
    const premier = groupe.enfants?.[0]?.route;
    if (premier && !this.groupeActif(groupe)) {
      this.groupeChoisi.set(groupe.libelle);
      void this.router.navigateByUrl(premier);
      return;
    }
    this.groupeChoisi.set(this.groupeOuvert()?.libelle === groupe.libelle ? '' : groupe.libelle);
  }

  /** Onglet choisi au clic ; une navigation le remet sur celui de la page. */
  private readonly ongletChoisi = signal<string | null>(null);

  readonly ongletOuvert = computed(() =>
    this.onglets().find((onglet) => onglet.id === this.ongletChoisi()) ?? this.ongletDeLaPage()
  );

  private readonly contenu = viewChild.required<ElementRef<HTMLElement>>('contenu');

  /** Intitule de l'ecran du poste, dans la barre fine. */
  readonly ecranPoste = computed(() => {
    const url = this.url();
    if (url.startsWith('/pdv/cuisine')) {
      return 'Ecran de preparation';
    }
    if (url.startsWith('/pdv/salle')) {
      return 'Plan de salle';
    }
    if (url.startsWith('/pdv/commandes')) {
      return 'Commande';
    }
    return 'Caisse';
  });

  constructor() {
    // Tableaux de tous les ecrans : les lignes defilent dans la hauteur restante de la fenetre.
    const destroyRef = inject(DestroyRef);
    // Profils et modules relus au serveur : a l'ouverture, toutes les 5 minutes et au retour sur l'onglet.
    this.auth.rafraichirProfil();
    const relire = () => document.visibilityState === 'visible' && this.auth.rafraichirProfil();
    const minuterie = setInterval(() => this.auth.rafraichirProfil(), 5 * 60_000);
    document.addEventListener('visibilitychange', relire);
    destroyRef.onDestroy(() => {
      clearInterval(minuterie);
      document.removeEventListener('visibilitychange', relire);
    });
    // Mot de passe provisoire : « Mon compte » s'ouvre tant qu'il n'est pas change.
    effect(() => {
      if (this.auth.utilisateur()?.motDePasseAChanger || this.auth.utilisateur()?.deuxFacteursAActiver) {
        this.compteOuvert.set(true);
      }
    });
    // Les ecrans de retrait et de transfert n'apparaissent qu'avec un entrepot.
    if (this.auth.estMateriaux() && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'MAGASINIER')) {
      this.lieux.chargerEtat();
    }
    // Options du point de vente (associes, circuit des especes) : elles montrent ou cachent des ecrans.
    if (this.auth.aModule('POINT_DE_VENTE') && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR', 'ASSOCIE')) {
      this.optionsPdv.charger();
    }
    if (this.avecVerrou || this.verrouAgence) {
      this.lireDelaiVerrou();
      this.surveillerInactivite(destroyRef);
    }
    if (this.posteCaissier) {
      this.verifierCaisse();
      // Le gerant peut affecter la caisse pendant que le caissier attend devant l'ecran.
      const relecture = window.setInterval(() => this.sansCaisse() && this.verifierCaisse(), 20_000);
      destroyRef.onDestroy(() => clearInterval(relecture));
    }
    const suivrePleinEcran = () => {
      this.pleinEcran.set(!!document.fullscreenElement);
      if (!document.fullscreenElement) {
        // Quitte par Echap ou le bouton : plus impose jusqu'a la prochaine connexion.
        this.affichageCaisse.noterPleinEcranQuitte();
      }
    };
    document.addEventListener('fullscreenchange', suivrePleinEcran);
    // Caisse et postes de travail en plein ecran par defaut : le navigateur ne l'accorde
    // que sur un geste, il est donc pris au premier clic ou a la premiere touche.
    const gestePleinEcran = (e: Event) => {
      if (e instanceof KeyboardEvent && (e.key === 'Escape' || e.key === 'F11')) {
        return;
      }
      if (this.estPoste || ecranDeCaisse(this.url())) {
        this.affichageCaisse.entrerPleinEcran();
      }
    };
    document.addEventListener('click', gestePleinEcran, true);
    document.addEventListener('keydown', gestePleinEcran, true);
    destroyRef.onDestroy(() => {
      document.removeEventListener('fullscreenchange', suivrePleinEcran);
      document.removeEventListener('click', gestePleinEcran, true);
      document.removeEventListener('keydown', gestePleinEcran, true);
    });
    afterNextRender(() => activerDefilementTableaux(this.contenu().nativeElement, destroyRef));
    // Rechargee a chaque ouverture : la session precedente du navigateur
    // pouvait appartenir a une autre entreprise.
    this.societeService.identite.set(null);
    if (!this.estSuperAdmin) {
      this.societeService.chargerIdentite().subscribe({ error: () => undefined });
    }
    this.router.events
      .pipe(filter((evenement) => evenement instanceof NavigationEnd))
      .subscribe(() => {
        this.ongletChoisi.set(null);
        this.groupeChoisi.set(null);
        if (this.petitEcran.matches) {
          this.panneauOuvert.set(false);
        }
      });
  }

  /** Un clic ouvre le panneau de l'onglet ; un second clic sur le meme le replie. */
  ouvrirOnglet(onglet: Onglet): void {
    if (onglet.id === this.ongletOuvert().id && this.panneauOuvert()) {
      this.panneauOuvert.set(false);
      return;
    }
    this.ongletChoisi.set(onglet.id);
    this.groupeChoisi.set(null);
    this.panneauOuvert.set(true);
  }

  /** L'onglet de la page reste marque, meme quand on en consulte un autre. */
  estOngletDeLaPage(onglet: Onglet): boolean {
    return onglet.id === this.ongletDeLaPage().id;
  }

  basculerPanneau(): void {
    this.panneauOuvert.update((ouvert) => !ouvert);
  }

  /** Menu du compte, ouvert par le nom ou l'avatar : « Mon compte » et deconnexion. */
  readonly menuCompte = signal(false);
  readonly installation = inject(InstallationService);

  installer(): void {
    this.menuCompte.set(false);
    void this.installation.installer();
  }
  readonly compteOuvert = signal(false);

  basculerMenuCompte(): void {
    this.menuCompte.update((ouvert) => !ouvert);
  }

  ouvrirMesBulletins(): void {
    this.menuCompte.set(false);
    void this.router.navigate(['/mes-bulletins']);
  }

  ouvrirGuide(): void {
    this.menuCompte.set(false);
    void this.router.navigate(['/guide']);
  }

  ouvrirCompte(): void {
    this.menuCompte.set(false);
    this.compteOuvert.set(true);
  }

  /** Un clic ailleurs referme le menu du compte. */
  clicDocument(evenement: MouseEvent): void {
    // Menus « ⋯ » des tableaux : un clic ailleurs, ou sur une de leurs actions, les referme.
    const cible = evenement.target as HTMLElement | null;
    const surResume = cible?.closest?.('details.menu-plus > summary');
    document.querySelectorAll<HTMLDetailsElement>('details.menu-plus[open]').forEach((d) => {
      if (!surResume || !d.contains(cible)) {
        d.open = false;
      }
    });
    if (this.menuCompte() && !(evenement.target as HTMLElement)?.closest?.('.zone-compte')) {
      this.menuCompte.set(false);
    }
  }

  deconnexion(): void {
    this.menuCompte.set(false);
    this.verrou.verrouiller();
    if (document.fullscreenElement) {
      void document.exitFullscreen();
    }
    this.auth.logout();
  }

  /** Plein ecran du navigateur : il ne s'obtient que d'un geste de l'utilisateur. */
  basculerPleinEcran(): void {
    if (document.fullscreenElement) {
      void document.exitFullscreen();
    } else {
      this.affichageCaisse.reprendrePleinEcran();
      void document.documentElement.requestFullscreen?.().catch(() => undefined);
    }
  }

  /** Delai de verrouillage regle par l'administrateur : reglages des agences pour le caissier d'agence, du point de vente sinon. */
  private lireDelaiVerrou(): void {
    const appliquer = (m?: number | null) => {
      if (m && m > 0) {
        this.verrou.minutes.set(m);
      }
    };
    if (this.verrouAgence) {
      inject(ReglagesAgencesService).reglages().subscribe({ next: (r) => appliquer(r.minutesVerrouCaisse) });
    } else {
      // Les reglages du point de vente sont deja lus au demarrage (options).
      effect(() => appliquer(this.optionsPdv.reglages()?.minutesVerrouCaisse));
    }
  }

  /** Sans geste pendant le delai regle, la caisse se verrouille d'elle-meme. */
  private surveillerInactivite(destroyRef: DestroyRef): void {
    let minuterie = 0;
    const relancer = () => {
      this.verrou.signalerActivite();
      clearTimeout(minuterie);
      minuterie = window.setTimeout(() => this.verrou.verrouiller(), this.verrou.minutes() * 60_000);
    };
    // Un nouveau delai s'applique tout de suite.
    effect(() => {
      this.verrou.minutes();
      relancer();
    });
    const evenements = ['pointerdown', 'keydown', 'touchstart'];
    evenements.forEach((e) => document.addEventListener(e, relancer, { passive: true }));
    relancer();
    destroyRef.onDestroy(() => {
      clearTimeout(minuterie);
      evenements.forEach((e) => document.removeEventListener(e, relancer));
    });
  }
}
