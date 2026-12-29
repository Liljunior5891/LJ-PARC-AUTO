import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import {
  authGuard,
  caisseBoutiqueGuard,
  entrepriseGuard,
  moduleGuard,
  posteGuard,
  roleGuard,
  varianteGuard
} from './core/auth/auth.guard';

import { serviceEnLigneGuard } from './core/services/installation-privee.service';

export const routes: Routes = [
  // Presentation de la plateforme, ouverte aux visiteurs, servie a la racine.
  {
    path: '',
    pathMatch: 'full',
    title: 'Nova — Logiciels de gestion pour entreprises',
    canMatch: [serviceEnLigneGuard],
    loadComponent: () => import('./pages/accueil/accueil').then((m) => m.Accueil)
  },
  {
    path: 'inscription',
    canMatch: [serviceEnLigneGuard],
    loadComponent: () => import('./pages/inscription/inscription').then((m) => m.Inscription),
    title: 'Creer un compte entreprise — Nova'
  },
  {
    // Lien envoye par e-mail a l'inscription : cree le compte et ouvre la session.
    path: 'inscription/confirmation',
    canMatch: [serviceEnLigneGuard],
    loadComponent: () => import('./pages/inscription/confirmation-inscription').then((m) => m.ConfirmationInscription),
    title: 'Confirmation de l\'inscription — Nova'
  },
  {
    // Carte en ligne ouverte par le code QR d'une table : sans compte, sans menu.
    path: 't/:jeton',
    loadComponent: () => import('./pages/carte-en-ligne/carte-en-ligne').then((m) => m.CarteEnLignePage),
    title: 'La carte'
  },
  // Marketplace : place de marche, boutiques et suivi de commande, sans compte ni menu.
  {
    path: 'marche',
    canMatch: [serviceEnLigneGuard],
    loadComponent: () => import('./pages/boutique-publique/marche').then((m) => m.MarchePage),
    title: 'Place de marche — Nova'
  },
  {
    path: 'boutique/:slug',
    loadComponent: () => import('./pages/boutique-publique/boutique-publique').then((m) => m.BoutiquePublique),
    title: 'Boutique en ligne'
  },
  {
    path: 'suivi/:jeton',
    loadComponent: () => import('./pages/boutique-publique/suivi-commande').then((m) => m.SuiviCommande),
    title: 'Suivi de commande'
  },
  // Gestion de presence : pointage depuis le telephone (code QR) et borne du lieu, sans compte ni menu.
  {
    path: 'pointage/:jeton',
    loadComponent: () => import('./pages/presence/pointage/pointage').then((m) => m.PointagePage),
    title: 'Pointage'
  },
  {
    path: 'borne-presence',
    loadComponent: () => import('./pages/presence/borne/borne').then((m) => m.BornePresencePage),
    title: 'Borne de pointage'
  },
  // Hotellerie : page publique de reservation et suivi par lien personnel, sans compte.
  {
    path: 'hotel-en-ligne/:code',
    loadComponent: () => import('./pages/hotel-en-ligne/hotel-en-ligne').then((m) => m.HotelEnLigne),
    title: 'Réserver une chambre — Nova'
  },
  {
    path: 'hotel-en-ligne/:code/suivi/:jeton',
    loadComponent: () => import('./pages/hotel-en-ligne/hotel-en-ligne').then((m) => m.HotelEnLigne),
    title: 'Ma réservation — Nova'
  },
  // Module Ecole : preinscription en ligne, sans compte.
  {
    path: 'inscription-ecole/:code',
    loadComponent: () => import('./pages/inscription-ecole/inscription-ecole').then((m) => m.InscriptionEcole),
    title: 'Préinscription — Nova'
  },
  // Module Ecole : espace parent, sans compte utilisateur ni menu (session propre au parent).
  {
    path: 'parent',
    loadComponent: () => import('./pages/parent/espace-parent').then((m) => m.EspaceParent),
    title: 'Espace parent — Nova'
  },
  // Nova Examen : espace eleve, sans compte utilisateur ni menu (session propre a l'eleve).
  {
    path: 'eleve',
    loadComponent: () => import('./pages/eleve/connexion-eleve').then((m) => m.ConnexionEleve),
    title: 'Espace eleve — Nova Examen'
  },
  {
    path: 'eleve/examens',
    loadComponent: () => import('./pages/eleve/espace-eleve').then((m) => m.EspaceEleve),
    title: 'Mes examens — Nova Examen'
  },
  {
    path: 'eleve/passation/:copieId',
    loadComponent: () => import('./pages/eleve/passation/passation-eleve').then((m) => m.PassationEleve),
    title: 'Examen en cours — Nova Examen'
  },
  {
    path: 'eleve/entree/:examenId/:code',
    loadComponent: () => import('./pages/eleve/espace-eleve').then((m) => m.EspaceEleve),
    title: 'Entree en salle — Nova Examen'
  },
  {
    path: 'eleve/resultats/:copieId',
    loadComponent: () => import('./pages/eleve/resultat-eleve').then((m) => m.ResultatEleve),
    title: 'Mon resultat — Nova Examen'
  },
  // Nova Examen, pages publiques : verification des certificats, concours ouverts au public.
  {
    path: 'verifier',
    loadComponent: () => import('./pages/public-examen/verification-certificat').then((m) => m.VerificationCertificat),
    title: 'Verifier un certificat — Nova Examen'
  },
  {
    path: 'verifier/:code',
    loadComponent: () => import('./pages/public-examen/verification-certificat').then((m) => m.VerificationCertificat),
    title: 'Verifier un certificat — Nova Examen'
  },
  {
    path: 'concours/:code',
    loadComponent: () => import('./pages/public-examen/concours-public').then((m) => m.ConcoursPublicPage),
    title: 'Concours — Nova Examen'
  },
  {
    path: 'concours/:code/suivi/:jeton',
    loadComponent: () => import('./pages/public-examen/suivi-inscription').then((m) => m.SuiviInscriptionPage),
    title: 'Mon inscription — Nova Examen'
  },
  {
    path: 'concours/:code/:id',
    loadComponent: () => import('./pages/public-examen/concours-public').then((m) => m.ConcoursPublicPage),
    title: 'Inscription au concours — Nova Examen'
  },
  {
    path: 'connexion',
    loadComponent: () => import('./pages/login/login').then((m) => m.Login),
    title: 'Connexion — Nova'
  },
  {
    path: '',
    loadComponent: () => import('./layout/shell').then((m) => m.Shell),
    canActivate: [authGuard],
    canActivateChild: [posteGuard],
    children: [
      // --- Module Gestion de parc : reserve aux entreprises qui l'ont active ---
      {
        path: '',
        canActivate: [moduleGuard('GESTION_PARC')],
        children: [
          {
            path: 'tableau-bord',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/tableau-bord/tableau-bord').then((m) => m.TableauBord),
            title: 'Tableau de bord — Nova'
          },
          {
            path: 'vue-parc',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/vue-parc/vue-parc').then((m) => m.VueParc),
            title: 'Vue globale du parc — Nova'
          },

          // --- Parc automobile -------------------------------------------------
          {
            // La liste des camions est fondue dans la vue du parc : l'ancienne adresse y mene.
            path: 'camions',
            pathMatch: 'full',
            redirectTo: 'vue-parc'
          },
          {
            path: 'camions/nouveau',
            loadComponent: () => import('./pages/camions/camion-fiche').then((m) => m.CamionFiche),
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            title: 'Nouveau vehicule — Nova'
          },
          {
            path: 'camions/:id',
            loadComponent: () => import('./pages/camions/camion-fiche').then((m) => m.CamionFiche),
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            title: 'Fiche vehicule — Nova'
          },
          {
            path: 'chauffeurs',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/chauffeurs/chauffeurs-liste').then((m) => m.ChauffeursListe),
            title: 'Chauffeurs — Nova'
          },
          {
            path: 'chauffeurs/nouveau',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/chauffeurs/chauffeur-fiche').then((m) => m.ChauffeurFiche),
            title: 'Nouveau chauffeur — Nova'
          },
          {
            path: 'chauffeurs/:id',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/chauffeurs/chauffeur-fiche').then((m) => m.ChauffeurFiche),
            title: 'Fiche chauffeur — Nova'
          },
          {
            path: 'affectations',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/affectations/affectations').then((m) => m.Affectations),
            title: 'Affectations — Nova'
          },
          {
            path: 'documents',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/documents/documents').then((m) => m.Documents),
            title: 'Documents — Nova'
          },

          // --- Exploitation ----------------------------------------------------
          {
            path: 'clients',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/clients/clients-liste').then((m) => m.ClientsListe),
            title: 'Clients — Nova'
          },
          {
            path: 'clients/nouveau',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/clients/client-fiche').then((m) => m.ClientFiche),
            title: 'Nouveau client — Nova'
          },
          {
            path: 'clients/:id',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/clients/client-fiche').then((m) => m.ClientFiche),
            title: 'Fiche client — Nova'
          },
          // Anciennes adresses des contrats : une redirection ne porte pas de garde
          // (Angular la refuse), c'est /recettes qui reserve l'ecran a la gestion.
          { path: 'locations', pathMatch: 'full', redirectTo: '/recettes' },
          { path: 'locations/nouveau', redirectTo: '/recettes' },
          { path: 'locations/:id', redirectTo: '/recettes' },
          {
            path: 'missions',
            loadComponent: () => import('./pages/missions/missions-liste').then((m) => m.MissionsListe),
            title: 'Missions — Nova'
          },
          {
            path: 'missions/nouvelle',
            loadComponent: () => import('./pages/missions/mission-fiche').then((m) => m.MissionFiche),
            title: 'Nouvelle mission — Nova'
          },
          {
            path: 'missions/:id',
            loadComponent: () => import('./pages/missions/mission-fiche').then((m) => m.MissionFiche),
            title: 'Mission — Nova'
          },
          {
            path: 'recettes',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/recettes/recettes').then((m) => m.Recettes),
            title: 'Recettes — Nova'
          },
          {
            path: 'depenses',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/depenses/depenses').then((m) => m.Depenses),
            title: 'Depenses — Nova'
          },
          {
            path: 'fournisseurs-parc',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/fournisseurs-parc/fournisseurs-parc').then((m) => m.FournisseursParc),
            title: 'Fournisseurs — Nova'
          },
          {
            path: 'carburant',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/carburant/carburant').then((m) => m.Carburant),
            title: 'Carburant — Nova'
          },
          {
            path: 'facturation',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/factures/factures').then((m) => m.Factures),
            title: 'Facturation — Nova'
          },
          {
            path: 'rentabilite',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/rentabilite/rentabilite').then((m) => m.Rentabilite),
            title: 'Rentabilite — Nova'
          },
          {
            path: 'gps',
            loadComponent: () => import('./pages/carte-parc/carte-parc').then((m) => m.CarteParc),
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            title: 'Carte du parc — Nova'
          },
          {
            path: 'maintenance',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/maintenance/maintenance').then((m) => m.Maintenance),
            title: 'Maintenance — Nova'
          },
          {
            path: 'direction',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/direction/direction').then((m) => m.Direction),
            title: 'Pilotage — Nova'
          },
          {
            path: 'rapports',
            canActivate: [roleGuard('ADMIN', 'GESTIONNAIRE_PARC')],
            loadComponent: () => import('./pages/rapports/rapports').then((m) => m.Rapports),
            title: 'Rapports — Nova'
          },
          {
            path: 'livraisons',
            loadComponent: () => import('./pages/livraisons/livraisons').then((m) => m.Livraisons),
            title: 'Livraisons — Nova'
          }
        ]
      },

      // --- Module Point de vente --------------------------------------------
      {
        path: 'pdv',
        canActivate: [moduleGuard('POINT_DE_VENTE')],
        children: [
          {
            // En restauration, la caisse est celle du comptoir, au nouveau format.
            path: 'caisse',
            canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR'), caisseBoutiqueGuard],
            loadComponent: () => import('./pages/pdv/caisse/caisse').then((m) => m.Caisse),
            title: 'Caisse — Nova'
          },
          {
            // Magasins et entrepots : quincaillerie uniquement, le serveur le verifie aussi.
            path: '',
            canActivate: [varianteGuard('POINT_DE_VENTE', 'MATERIAUX')],
            children: [
              {
                path: 'lieux',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/lieux/lieux').then((m) => m.LieuxPdv),
                title: 'Magasins et entrepots — Nova'
              },
              {
                path: 'stock-lieu',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'MAGASINIER')],
                loadComponent: () => import('./pages/pdv/stock-lieu/stock-lieu').then((m) => m.StockLieuPdv),
                title: 'Stock par lieu — Nova'
              },
              {
                path: 'retraits',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'MAGASINIER')],
                loadComponent: () => import('./pages/pdv/retraits/retraits').then((m) => m.RetraitsPdv),
                title: 'Bons de retrait — Nova'
              },
              {
                path: 'transferts',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'MAGASINIER')],
                loadComponent: () => import('./pages/pdv/transferts/transferts').then((m) => m.TransfertsPdv),
                title: 'Transferts — Nova'
              }
            ]
          },
          // Espace de l'associe, un ecran par menu : tableau de bord, sous-compte, fonds de reserve commun.
          {
            path: 'tableau-associe',
            canActivate: [roleGuard('ASSOCIE')],
            data: { vue: 'tableau' },
            loadComponent: () => import('./pages/pdv/espace-associe/espace-associe').then((m) => m.EspaceAssociePdv),
            title: 'Mon tableau de bord — Nova'
          },
          // Les produits finances sont un onglet de « Mon compte ».
          {
            path: 'mon-compte/produits/:id',
            canActivate: [roleGuard('ASSOCIE')],
            loadComponent: () => import('./pages/pdv/mes-produits-finances/detail-compte-finance').then((m) => m.DetailCompteFinance),
            title: 'Detail du compte finance — Nova'
          },
          { path: 'mes-produits-finances', redirectTo: () => inject(Router).createUrlTree(['/pdv/mon-compte'], { queryParams: { vue: 'produits' } }) },
          {
            path: 'mon-compte',
            canActivate: [roleGuard('ASSOCIE')],
            data: { vue: 'compte' },
            loadComponent: () => import('./pages/pdv/espace-associe/espace-associe').then((m) => m.EspaceAssociePdv),
            title: 'Mon compte associe — Nova'
          },
          {
            path: 'fonds-associe',
            canActivate: [roleGuard('ASSOCIE')],
            data: { vue: 'fonds' },
            loadComponent: () => import('./pages/pdv/espace-associe/espace-associe').then((m) => m.EspaceAssociePdv),
            title: 'Fonds de reserve — Nova'
          },
          {
            // Versements de leur part aux associes : depots en banque saisis par le gerant.
            path: 'versements-associes',
            canActivate: [roleGuard('ADMIN', 'GERANT')],
            loadComponent: () => import('./pages/pdv/versements-associes/versements-associes').then((m) => m.VersementsAssociesPdv),
            title: 'Versements aux associes — Nova'
          },
          {
            path: 'produits-finances/:id',
            canActivate: [roleGuard('ADMIN', 'GERANT')],
            loadComponent: () => import('./pages/pdv/comptes-speciaux/detail-compte-admin').then((m) => m.DetailCompteAdmin),
            title: 'Detail du compte finance — Nova'
          },
          {
            // Comptes speciaux des produits finances par les associes (administrateur ; le gerant consulte).
            path: 'produits-finances',
            canActivate: [roleGuard('ADMIN', 'GERANT')],
            loadComponent: () => import('./pages/pdv/comptes-speciaux/comptes-speciaux').then((m) => m.ComptesSpeciauxPdv),
            title: 'Produits finances — Nova'
          },
          {
            // Benefices des associes : l'administrateur voit tout, un associe sa seule part.
            path: 'benefices',
            canActivate: [roleGuard('ADMIN', 'ASSOCIE')],
            loadComponent: () => import('./pages/pdv/benefices/benefices').then((m) => m.BeneficesPdv),
            title: 'Benefices des associes — Nova'
          },
          {
            path: 'reglages-materiaux',
            pathMatch: 'full',
            redirectTo: 'reglages'
          },
          {
            path: 'ventes',
            canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR')],
            loadComponent: () => import('./pages/pdv/ventes/ventes').then((m) => m.VentesPdv),
            title: 'Ventes — Nova'
          },
          {
            // Bar, restaurant, cafe : service en salle et ecrans de preparation.
            path: '',
            canActivate: [varianteGuard('POINT_DE_VENTE', 'RESTAURATION')],
            children: [
              {
                path: 'salle',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR')],
                loadComponent: () => import('./pages/pdv/salle/salle').then((m) => m.SallePdv),
                title: 'Plan de salle — Nova'
              },
              {
                path: 'comptoir',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR')],
                loadComponent: () => import('./pages/pdv/commande/commande').then((m) => m.CommandePdv),
                title: 'Caisse — Nova'
              },
              {
                path: 'commandes/:id',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR')],
                loadComponent: () => import('./pages/pdv/commande/commande').then((m) => m.CommandePdv),
                title: 'Commande — Nova'
              },
              {
                path: 'cuisine',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'PREPARATEUR')],
                loadComponent: () => import('./pages/pdv/cuisine/cuisine').then((m) => m.CuisinePdv),
                title: 'Cuisine et bar — Nova'
              },
              {
                path: 'ecrans',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/ecrans/ecrans').then((m) => m.EcransPdv),
                title: 'Postes et imprimantes — Nova'
              },
              {
                path: 'options-plats',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/options-plats/options-plats').then((m) => m.OptionsPlatsPdv),
                title: 'Options des plats — Nova'
              },
              {
                path: 'codes-qr',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/codes-qr/codes-qr').then((m) => m.CodesQrPdv),
                title: 'Codes QR — Nova'
              },
              {
                path: 'plan-salle',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/plan-salle/plan-salle').then((m) => m.PlanSallePdv),
                title: 'Salles et tables — Nova'
              }
            ]
          },
          {
            // Pilotage et catalogue : reserves au gerant et a l'administrateur.
            path: '',
            canActivate: [roleGuard('ADMIN', 'GERANT')],
            children: [
              {
                path: 'tableau-bord',
                loadComponent: () =>
                  import('./pages/pdv/tableau-bord/tableau-bord-pdv').then((m) => m.TableauBordPdvPage),
                title: 'Tableau de bord des ventes — Nova'
              },
              {
                path: 'articles',
                loadComponent: () => import('./pages/pdv/articles/articles').then((m) => m.ArticlesPdv),
                title: 'Produits — Nova'
              },
              {
                path: 'categories',
                loadComponent: () => import('./pages/pdv/categories/categories').then((m) => m.CategoriesPdv),
                title: 'Categories — Nova'
              },
              {
                path: 'stock/commandes/:id',
                loadComponent: () => import('./pages/pdv/stock/commande-fournisseur').then((m) => m.CommandeFournisseurPdv),
                title: 'Commande fournisseur — Nova'
              },
              {
                path: 'rapports',
                loadComponent: () => import('./pages/pdv/rapports/rapports').then((m) => m.RapportsPdv),
                title: 'Rapports du point de vente — Nova'
              },
              {
                path: 'inventaire',
                loadComponent: () => import('./pages/pdv/inventaire/inventaire').then((m) => m.InventairePdv),
                title: 'Inventaire — Nova'
              },
              {
                path: 'stock',
                loadComponent: () => import('./pages/pdv/stock/stock').then((m) => m.StockPdv),
                title: 'Reapprovisionnement — Nova'
              },
              {
                // Circuit des especes (option des reglages) : remises a recompter, coffre, compte de l'entreprise.
                path: 'tresorerie',
                loadComponent: () => import('./pages/pdv/tresorerie/tresorerie').then((m) => m.TresoreriePdv),
                title: 'Remises et coffre — Nova'
              },
              {
                path: 'reglages',
                canActivate: [roleGuard('ADMIN')],
                loadComponent: () => import('./pages/pdv/reglages/reglages').then((m) => m.ReglagesPdvPage),
                title: 'Reglages du point de vente — Nova'
              },
              {
                path: 'fournisseurs',
                loadComponent: () => import('./pages/pdv/fournisseurs/fournisseurs').then((m) => m.FournisseursPdv),
                title: 'Fournisseurs — Nova'
              },
              {
                path: 'depenses',
                loadComponent: () => import('./pages/pdv/depenses/depenses').then((m) => m.DepensesPdv),
                title: 'Depenses — Nova'
              },
              {
                path: 'hors-ligne',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/hors-ligne/hors-ligne-pdv').then((m) => m.HorsLignePdv),
                title: 'Ventes hors ligne — Nova'
              },
              {
                // Apports des associes et fonds de reserve, en onglets.
                path: 'fonds',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/fonds/fonds').then((m) => m.FondsPdv),
                title: 'Fonds — Nova'
              },
              { path: 'apports', redirectTo: '/pdv/fonds?onglet=apports' },
              { path: 'fonds-reserve', redirectTo: '/pdv/fonds?onglet=reserve' },
              {
                path: 'validations-caisse',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/validations-caisse/validations-caisse').then((m) => m.ValidationsCaissePdv),
                title: 'Depenses de caisse a valider — Nova'
              },
              {
                path: 'caisses',
                loadComponent: () => import('./pages/pdv/caisses/caisses').then((m) => m.CaissesPdv),
                title: 'Caisses — Nova'
              },
              {
                path: 'caisses/:id',
                loadComponent: () => import('./pages/pdv/sessions/sessions').then((m) => m.SessionsPdv),
                title: 'Historique de la caisse — Nova'
              },
              {
                path: 'caisses/:id/sessions/:session',
                loadComponent: () => import('./pages/pdv/session-detail/session-detail').then((m) => m.SessionDetailPdv),
                title: 'Session de caisse — Nova'
              },
              { path: 'sessions', pathMatch: 'full', redirectTo: 'caisses' }
            ]
          },
          {
            // Quincaillerie et materiaux : comptes clients, credit, devis et reglages.
            path: '',
            canActivate: [varianteGuard('POINT_DE_VENTE', 'MATERIAUX')],
            children: [
              {
                path: 'clients',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/clients/clients').then((m) => m.ClientsPdv),
                title: 'Comptes clients — Nova'
              },
              {
                path: 'livraisons',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER')],
                loadComponent: () => import('./pages/pdv/livraisons/livraisons').then((m) => m.LivraisonsPdv),
                title: 'Reste a livrer — Nova'
              },
              {
                path: 'retours',
                canActivate: [roleGuard('ADMIN', 'GERANT', 'CAISSIER')],
                loadComponent: () => import('./pages/pdv/retours/retours').then((m) => m.RetoursPdv),
                title: 'Retours et echanges — Nova'
              },
              {
                path: 'devis',
                canActivate: [roleGuard('ADMIN', 'GERANT')],
                loadComponent: () => import('./pages/pdv/devis/devis').then((m) => m.DevisPdv),
                title: 'Devis — Nova'
              }
            ]
          },
          { path: '', pathMatch: 'full', redirectTo: 'caisse' }
        ]
      },

      // --- Module Gestion de presence -------------------------------------------
      {
        path: 'presence',
        canActivate: [moduleGuard('PRESENCE')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'tableau-bord' },
          {
            path: 'tableau-bord',
            loadComponent: () => import('./pages/presence/tableau-bord/tableau-bord-presence').then((m) => m.TableauBordPresence),
            title: 'Presences du jour — Nova'
          },
          {
            path: 'employes',
            loadComponent: () => import('./pages/presence/employes/employes').then((m) => m.EmployesPresence),
            title: 'Employes — Nova'
          },
          {
            path: 'employes/:id',
            loadComponent: () => import('./pages/presence/fiche/fiche-employe').then((m) => m.FicheEmploye),
            title: 'Fiche de presence — Nova'
          },
          {
            path: 'conges',
            loadComponent: () => import('./pages/presence/conges/conges').then((m) => m.CongesPresence),
            title: 'Congés et permissions — Nova'
          },
          {
            path: 'rapports',
            loadComponent: () => import('./pages/presence/rapports/rapports-presence').then((m) => m.RapportsPresence),
            title: 'Rapports de présence — Nova'
          },
          {
            path: 'lieux',
            loadComponent: () => import('./pages/presence/lieux/lieux').then((m) => m.LieuxPresence),
            title: 'Lieux et bornes — Nova'
          },
          {
            path: 'reglages',
            loadComponent: () => import('./pages/presence/reglages/reglages-presence').then((m) => m.ReglagesPresence),
            title: 'Horaire et jours fériés — Nova'
          }
        ]
      },

      // --- Module Paie et RH -----------------------------------------------------
      {
        path: 'paie',
        canActivate: [moduleGuard('PAIE')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'bulletins' },
          {
            path: 'bulletins',
            loadComponent: () => import('./pages/paie/bulletins/bulletins-paie').then((m) => m.BulletinsPaie),
            title: 'Bulletins du mois — Nova'
          },
          {
            path: 'employes',
            loadComponent: () => import('./pages/paie/employes/employes-paie').then((m) => m.EmployesPaie),
            title: 'Personnel — Nova'
          },
          {
            path: 'avances',
            loadComponent: () => import('./pages/paie/avances/avances-paie').then((m) => m.AvancesPaie),
            title: 'Avances sur salaire — Nova'
          },
          {
            path: 'reglages',
            loadComponent: () => import('./pages/paie/reglages/reglages-paie').then((m) => m.ReglagesPaie),
            title: 'Cotisations et impot — Nova'
          }
        ]
      },
      {
        // Bulletins de l'employe connecte, quel que soit son profil.
        path: 'mes-bulletins',
        loadComponent: () => import('./pages/paie/mes-bulletins/mes-bulletins').then((m) => m.MesBulletins),
        title: 'Mes bulletins de paie — Nova'
      },

      // --- Module Comptabilite -------------------------------------------------
      {
        path: 'compta',
        canActivate: [moduleGuard('COMPTABILITE')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'ecritures' },
          {
            path: 'ecritures',
            loadComponent: () => import('./pages/compta/ecritures/ecritures-compta').then((m) => m.EcrituresCompta),
            title: 'Écritures — Nova'
          },
          {
            path: 'grand-livre',
            loadComponent: () => import('./pages/compta/grand-livre/grand-livre-compta').then((m) => m.GrandLivreCompta),
            title: 'Grand livre et balance — Nova'
          },
          {
            path: 'etats',
            loadComponent: () => import('./pages/compta/etats/etats-compta').then((m) => m.EtatsCompta),
            title: 'Bilan et résultat — Nova'
          },
          {
            path: 'tva',
            loadComponent: () => import('./pages/compta/tva/tva-compta').then((m) => m.TvaCompta),
            title: 'TVA — Nova'
          },
          {
            path: 'rapprochement',
            loadComponent: () => import('./pages/compta/rapprochement/rapprochement-compta').then((m) => m.RapprochementCompta),
            title: 'Rapprochement bancaire — Nova'
          },
          {
            path: 'cloture',
            loadComponent: () => import('./pages/compta/cloture/cloture-compta').then((m) => m.ClotureCompta),
            title: 'Clôture des mois — Nova'
          },
          {
            path: 'plan',
            loadComponent: () => import('./pages/compta/plan/plan-compta').then((m) => m.PlanCompta),
            title: 'Plan comptable — Nova'
          }
        ]
      },

      // --- Module Hotellerie ---------------------------------------------------------
      {
        path: 'hotel',
        canActivate: [moduleGuard('HOTEL')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'tableau-de-bord' },
          {
            path: 'tableau-de-bord',
            canActivate: [roleGuard('ADMIN', 'RECEPTIONNISTE')],
            loadComponent: () => import('./pages/hotel/tableau-bord/tableau-bord-hotel').then((m) => m.TableauBordHotel),
            title: 'Hôtel — Nova'
          },
          {
            path: 'reception',
            canActivate: [roleGuard('ADMIN', 'RECEPTIONNISTE')],
            loadComponent: () => import('./pages/hotel/reception/vue-hotel').then((m) => m.VueHotel),
            title: 'Vue de l\'hôtel — Nova'
          },
          {
            path: 'planning',
            canActivate: [roleGuard('ADMIN', 'RECEPTIONNISTE')],
            loadComponent: () => import('./pages/hotel/planning/planning-hotel').then((m) => m.PlanningHotel),
            title: 'Planning des chambres — Nova'
          },
          {
            path: 'reservations',
            canActivate: [roleGuard('ADMIN', 'RECEPTIONNISTE')],
            loadComponent: () => import('./pages/hotel/reservations/reservations-hotel').then((m) => m.ReservationsHotel),
            title: 'Réservations — Nova'
          },
          {
            path: 'encaissements',
            canActivate: [roleGuard('ADMIN', 'RECEPTIONNISTE')],
            loadComponent: () => import('./pages/hotel/encaissements/encaissements-hotel').then((m) => m.EncaissementsHotel),
            title: 'Encaissements de l\'hôtel — Nova'
          },
          {
            path: 'menage',
            loadComponent: () => import('./pages/hotel/menage/menage-hotel').then((m) => m.MenageHotel),
            title: 'Ménage et maintenance — Nova'
          },
          { path: 'configuration', pathMatch: 'full', redirectTo: 'chambres-tarifs/types' },
          { path: 'chambres-tarifs', pathMatch: 'full', redirectTo: 'chambres-tarifs/types' },
          {
            path: 'chambres-tarifs/types',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/hotel/configuration/configuration-hotel').then((m) => m.ConfigurationHotel),
            data: { onglet: 'types' },
            title: 'Types et prix — Nova'
          },
          {
            path: 'chambres-tarifs/chambres',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/hotel/configuration/configuration-hotel').then((m) => m.ConfigurationHotel),
            data: { onglet: 'chambres' },
            title: 'Chambres — Nova'
          },
          {
            path: 'chambres-tarifs/saisons',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/hotel/configuration/configuration-hotel').then((m) => m.ConfigurationHotel),
            data: { onglet: 'saisons' },
            title: 'Saisons — Nova'
          },
          {
            path: 'chambres-tarifs/prestations',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/hotel/configuration/configuration-hotel').then((m) => m.ConfigurationHotel),
            data: { onglet: 'prestations' },
            title: 'Prestations — Nova'
          },
          {
            path: 'reglages',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/hotel/configuration/configuration-hotel').then((m) => m.ConfigurationHotel),
            data: { onglet: 'reglages' },
            title: 'Réglages de l\'hôtel — Nova'
          },
          {
            path: 'reversements',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/marketplace/reversements').then((m) => m.Reversements),
            title: 'Reversements — Nova'
          }
        ]
      },

      // --- Module Ecole et universite ---------------------------------------------
      {
        path: 'ecole',
        canActivate: [moduleGuard('ECOLE')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'inscriptions' },
          {
            path: 'inscriptions',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/inscriptions/inscriptions-ecole').then((m) => m.InscriptionsEcole),
            title: 'Inscriptions — Nova'
          },
          {
            path: 'encaissements',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/caisse/caisse-ecole').then((m) => m.CaisseEcole),
            title: 'Encaissements — Nova'
          },
          {
            path: 'frais',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/frais/frais-ecole').then((m) => m.FraisEcole),
            title: 'Frais de scolarité — Nova'
          },
          {
            path: 'notes',
            canActivate: [roleGuard('ADMIN', 'PROF')],
            loadComponent: () => import('./pages/ecole/notes/notes-ecole').then((m) => m.NotesEcole),
            title: 'Notes — Nova'
          },
          {
            path: 'bulletins',
            canActivate: [roleGuard('ADMIN', 'PROF')],
            loadComponent: () => import('./pages/ecole/bulletins/bulletins-ecole').then((m) => m.BulletinsEcole),
            title: 'Bulletins — Nova'
          },
          {
            path: 'appel',
            loadComponent: () => import('./pages/ecole/appel/appel-ecole').then((m) => m.AppelEcole),
            title: 'Appel et absences — Nova'
          },
          {
            path: 'discipline',
            loadComponent: () => import('./pages/ecole/discipline/discipline-ecole').then((m) => m.DisciplineEcole),
            title: 'Discipline — Nova'
          },
          {
            path: 'emploi-du-temps',
            loadComponent: () => import('./pages/ecole/emploi-du-temps/emploi-du-temps-ecole').then((m) => m.EmploiDuTempsEcole),
            title: 'Emploi du temps — Nova'
          },
          {
            path: 'tableau-de-bord',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/ecole/tableau-bord/tableau-bord-ecole').then((m) => m.TableauBordEcolePage),
            title: 'Tableau de bord — Nova'
          },
          {
            path: 'pointage',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT')],
            loadComponent: () => import('./pages/ecole/pointage/pointage-ecole').then((m) => m.PointageEcolePage),
            title: 'Pointage par badge — Nova'
          },
          {
            path: 'cahier-de-texte',
            loadComponent: () => import('./pages/ecole/cahier/cahier-ecole').then((m) => m.CahierEcole),
            title: 'Cahier de texte — Nova'
          },
          {
            path: 'services',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/services/services-ecole').then((m) => m.ServicesEcolePage),
            title: 'Cantine et transport — Nova'
          },
          {
            path: 'bibliotheque',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT')],
            loadComponent: () => import('./pages/ecole/bibliotheque/bibliotheque-ecole').then((m) => m.BibliothequeEcole),
            title: 'Bibliothèque — Nova'
          },
          {
            path: 'fin-annee',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/ecole/fin-annee/fin-annee-ecole').then((m) => m.FinAnneeEcole),
            title: 'Fin d\'année — Nova'
          },
          {
            path: 'certificats',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/certificats/certificats-ecole').then((m) => m.CertificatsEcole),
            title: 'Certificats et attestations — Nova'
          },
          {
            path: 'preinscriptions',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/preinscriptions/preinscriptions-ecole').then((m) => m.PreinscriptionsEcole),
            title: 'Préinscriptions — Nova'
          },
          {
            path: 'reversements',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/marketplace/reversements').then((m) => m.Reversements),
            title: 'Reversements — Nova'
          },
          {
            path: 'badges',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/badges/badges-ecole').then((m) => m.BadgesEcole),
            title: 'Badges — Nova'
          },
          {
            path: 'parents',
            canActivate: [roleGuard('ADMIN', 'SECRETARIAT_ECOLE')],
            loadComponent: () => import('./pages/ecole/parents/parents-ecole').then((m) => m.ParentsEcole),
            title: 'Espace parent — Nova'
          },
          {
            path: 'reglages',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/ecole/reglages/reglages-ecole').then((m) => m.ReglagesEcolePage),
            title: 'Réglages de l\'école — Nova'
          },
          // Structure, eleves et profs : les ecrans de Nova Examen, partages.
          {
            path: 'eleves',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/examen/eleves/eleves-examen').then((m) => m.ElevesExamen),
            title: 'Élèves — Nova'
          },
          {
            path: 'profs',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/examen/profs/profs-examen').then((m) => m.ProfsExamen),
            title: 'Professeurs — Nova'
          },
          {
            path: 'structure',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/examen/structure/structure-examen').then((m) => m.StructureExamen),
            title: 'Établissements et classes — Nova'
          }
        ]
      },

      // --- Module Nova Examen ---------------------------------------------------
      {
        path: 'examen',
        canActivate: [moduleGuard('EXAMEN')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'tableau-bord' },
          {
            path: 'tableau-bord',
            loadComponent: () => import('./pages/examen/tableau-bord/tableau-bord-examen').then((m) => m.TableauBordExamen),
            title: 'Tableau de bord — Nova'
          },
          {
            path: 'examens',
            loadComponent: () => import('./pages/examen/examens/examens-liste').then((m) => m.ExamensListe),
            title: 'Examens — Nova'
          },
          {
            path: 'examens/:id',
            loadComponent: () => import('./pages/examen/edition/edition-examen').then((m) => m.EditionExamen),
            title: 'Examen — Nova'
          },
          {
            path: 'examens/:id/suivi',
            loadComponent: () => import('./pages/examen/suivi/suivi-examen').then((m) => m.SuiviExamenPage),
            title: 'Suivi des copies — Nova'
          },
          {
            path: 'salle',
            canActivate: [roleGuard('ADMIN', 'PROF', 'SURVEILLANT')],
            loadComponent: () => import('./pages/examen/salle/kit-salle').then((m) => m.KitSalle),
            title: 'Kit de salle — Nova'
          },
          {
            path: 'examens/:id/entree',
            canActivate: [roleGuard('ADMIN', 'PROF', 'SURVEILLANT')],
            loadComponent: () => import('./pages/examen/entree/entree-salle').then((m) => m.EntreeSalle),
            title: 'Code d\'entree — Nova'
          },
          {
            path: 'examens/:id/correction',
            canActivate: [roleGuard('ADMIN', 'PROF', 'CORRECTEUR')],
            loadComponent: () => import('./pages/examen/correction/correction-liste').then((m) => m.CorrectionListe),
            title: 'Correction — Nova'
          },
          {
            path: 'examens/:id/correction/:copieId',
            canActivate: [roleGuard('ADMIN', 'PROF', 'CORRECTEUR')],
            loadComponent: () => import('./pages/examen/correction/correction-copie').then((m) => m.CorrectionCopie),
            title: 'Correction d\'une copie — Nova'
          },
          {
            path: 'examens/:id/statistiques',
            canActivate: [roleGuard('ADMIN', 'PROF', 'CORRECTEUR')],
            loadComponent: () => import('./pages/examen/statistiques/statistiques-examen').then((m) => m.StatistiquesExamenPage),
            title: 'Statistiques — Nova'
          },
          {
            path: 'examens/:id/inscriptions',
            canActivate: [roleGuard('ADMIN', 'PROF')],
            loadComponent: () => import('./pages/examen/inscriptions/inscriptions-concours').then((m) => m.InscriptionsConcours),
            title: 'Inscriptions au concours — Nova'
          },
          {
            path: 'bulletins',
            canActivate: [roleGuard('ADMIN', 'PROF')],
            loadComponent: () => import('./pages/examen/bulletins/bulletins-examen').then((m) => m.BulletinsExamen),
            title: 'Bulletins — Nova'
          },
          {
            path: 'eleves',
            canActivate: [roleGuard('ADMIN', 'PROF')],
            loadComponent: () => import('./pages/examen/eleves/eleves-examen').then((m) => m.ElevesExamen),
            title: 'Eleves — Nova'
          },
          {
            path: 'profs',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/examen/profs/profs-examen').then((m) => m.ProfsExamen),
            title: 'Professeurs — Nova'
          },
          {
            path: 'structure',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/examen/structure/structure-examen').then((m) => m.StructureExamen),
            title: 'Etablissements — Nova'
          }
        ]
      },

      // --- Module Agences multiservices -----------------------------------------
      {
        path: 'agences',
        canActivate: [moduleGuard('AGENCES')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'tableau-bord' },
          {
            path: 'tableau-bord',
            loadComponent: () => import('./pages/agences/tableau-bord/tableau-bord-agences').then((m) => m.TableauBordAgencesPage),
            title: 'Tableau de bord des agences — Nova'
          },
          {
            path: 'cartes',
            loadComponent: () => import('./pages/agences/cartes/cartes-agences').then((m) => m.CartesAgences),
            title: 'Cartes prepayees — Nova'
          },
          {
            path: 'depenses',
            loadComponent: () => import('./pages/agences/depenses/depenses-agences').then((m) => m.DepensesAgences),
            title: 'Depenses des agences — Nova'
          },
          {
            path: 'credits',
            loadComponent: () => import('./pages/agences/credits/credits-agences').then((m) => m.CreditsAgences),
            title: 'Credits et dettes — Nova'
          },
          {
            path: 'fonds',
            loadComponent: () => import('./pages/agences/fonds/fonds-agences').then((m) => m.FondsAgences),
            title: 'Fonds et capitaux — Nova'
          },
          {
            path: 'rapprochement',
            loadComponent: () => import('./pages/agences/rapprochement/rapprochement').then((m) => m.RapprochementCommissions),
            title: 'Rapprochement des commissions — Nova'
          },
          {
            path: 'rapports',
            loadComponent: () => import('./pages/agences/rapports/rapports-agences').then((m) => m.RapportsAgences),
            title: 'Rapports des agences — Nova'
          },
          {
            path: 'cloture',
            loadComponent: () => import('./pages/agences/cloture/cloture').then((m) => m.ClotureAgencePage),
            title: 'Cloture de caisse — Nova'
          },
          {
            path: 'audit',
            loadComponent: () => import('./pages/agences/audit/audit-agences').then((m) => m.AuditAgences),
            title: 'Journal d\'audit — Nova'
          },
          {
            // La saisie se fait dans une fenetre de l'ecran des transactions.
            path: 'operation',
            pathMatch: 'full',
            redirectTo: () => inject(Router).createUrlTree(['/agences/transactions'], { queryParams: { nouvelle: 1 } })
          },
          {
            path: 'transactions',
            loadComponent: () => import('./pages/agences/transactions/transactions').then((m) => m.TransactionsAgences),
            title: 'Transactions des agences — Nova'
          },
          {
            path: 'caisses',
            loadComponent: () => import('./pages/agences/caisses/caisses-agences').then((m) => m.CaissesAgences),
            title: 'Caisses des caissiers — Nova'
          },
          {
            path: 'mouvements',
            loadComponent: () => import('./pages/agences/mouvements/mouvements').then((m) => m.MouvementsAgences),
            title: 'Mouvements entre comptes — Nova'
          },
          {
            path: 'soldes',
            loadComponent: () => import('./pages/agences/soldes/soldes').then((m) => m.SoldesAgences),
            title: 'Soldes et tresorerie — Nova'
          },
          {
            path: 'hors-ligne',
            canActivate: [roleGuard('ADMIN', 'SUPERVISEUR_AGENCE')],
            loadComponent: () => import('./pages/agences/hors-ligne/conflits-hors-ligne').then((m) => m.ConflitsHorsLigne),
            title: 'Operations hors ligne — Nova'
          },
          {
            path: 'agences',
            loadComponent: () => import('./pages/agences/liste/agences-liste').then((m) => m.AgencesListe),
            title: 'Agences — Nova'
          },
          {
            path: 'services',
            loadComponent: () => import('./pages/agences/services/services-agences').then((m) => m.ServicesAgences),
            title: 'Services et operations — Nova'
          },
          {
            path: 'baremes',
            loadComponent: () => import('./pages/agences/baremes/baremes').then((m) => m.BaremesAgences),
            title: 'Baremes de commission — Nova'
          },
          {
            path: 'reglages',
            canActivate: [roleGuard('ADMIN')],
            loadComponent: () => import('./pages/agences/reglages/reglages-agences').then((m) => m.ReglagesAgencesPage),
            title: 'Reglages des agences — Nova'
          }
        ]
      },

      // Argent des ventes en ligne du par Nova : reste accessible si la Marketplace est arretee.
      {
        path: 'reversements',
        loadComponent: () => import('./pages/marketplace/reversements').then((m) => m.Reversements),
        canActivate: [roleGuard('ADMIN')],
        title: 'Reversements des ventes en ligne — Nova'
      },

      // --- Module Marketplace ------------------------------------------------
      {
        path: 'marketplace',
        canActivate: [moduleGuard('MARKETPLACE'), roleGuard('ADMIN', 'GERANT', 'GESTIONNAIRE_PARC')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'commandes' },
          {
            path: 'commandes',
            loadComponent: () => import('./pages/marketplace/commandes-en-ligne').then((m) => m.CommandesEnLigne),
            title: 'Commandes en ligne — Nova'
          },
          {
            path: 'locations',
            loadComponent: () => import('./pages/marketplace/demandes-location').then((m) => m.DemandesLocation),
            title: 'Demandes de location — Nova'
          },
          {
            path: 'offres',
            loadComponent: () => import('./pages/marketplace/offres').then((m) => m.OffresMarketplace),
            title: 'Offres en ligne — Nova'
          },
          {
            path: 'boutique',
            loadComponent: () => import('./pages/marketplace/ma-boutique').then((m) => m.MaBoutique),
            title: 'Ma boutique en ligne — Nova'
          }
        ]
      },

      // --- Socle commun a tous les modules ------------------------------------
      {
        // Ouvert depuis le menu de l'avatar ; le contenu suit le profil de l'utilisateur.
        path: 'guide',
        loadComponent: () => import('./pages/guide/guide').then((m) => m.Guide),
        title: "Guide d'utilisation — Nova"
      },
      {
        path: 'modules',
        loadComponent: () => import('./pages/modules/modules').then((m) => m.Modules),
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        title: 'Modules — Nova'
      },
      // --- Journal d'audit des modules (hors Agences, qui a le sien) ------------
      {
        path: 'journal-audit',
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        children: [
          {
            path: '',
            loadComponent: () => import('./pages/journal-audit/journal-audit').then((m) => m.JournalAudit),
            title: 'Journal d\'audit — Nova'
          },
          {
            path: 'parc',
            canActivate: [moduleGuard('GESTION_PARC')],
            data: { modules: 'PARC,EXPLOITATION,FINANCES,MAINTENANCE,GPS', titre: 'Journal d\'audit de la gestion de parc' },
            loadComponent: () => import('./pages/journal-audit/journal-audit').then((m) => m.JournalAudit),
            title: 'Journal d\'audit du parc — Nova'
          },
          {
            path: 'pdv',
            canActivate: [moduleGuard('POINT_DE_VENTE')],
            data: { modules: 'POINT_DE_VENTE', titre: 'Journal d\'audit du point de vente' },
            loadComponent: () => import('./pages/journal-audit/journal-audit').then((m) => m.JournalAudit),
            title: 'Journal d\'audit du point de vente — Nova'
          },
          {
            path: 'marketplace',
            canActivate: [moduleGuard('MARKETPLACE')],
            data: { modules: 'MARKETPLACE', titre: 'Journal d\'audit de la marketplace' },
            loadComponent: () => import('./pages/journal-audit/journal-audit').then((m) => m.JournalAudit),
            title: 'Journal d\'audit de la marketplace — Nova'
          }
        ]
      },
      {
        path: 'notifications',
        loadComponent: () => import('./pages/notifications/preferences-notifications').then((m) => m.PreferencesNotifications),
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        title: 'Notifications — Nova'
      },
      {
        path: 'utilisateurs',
        loadComponent: () => import('./pages/utilisateurs/utilisateurs').then((m) => m.Utilisateurs),
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        title: 'Utilisateurs — Nova'
      },
      {
        path: 'parametrage',
        loadComponent: () => import('./pages/parametrage/parametrage').then((m) => m.Parametrage),
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        title: 'Parametrage — Nova'
      },
      {
        // « Mon compte » s'ouvre sous l'avatar : l'ancienne adresse ramene a l'accueil.
        path: 'mon-compte',
        pathMatch: 'full',
        redirectTo: ''
      },

      // --- Console de l'exploitant de la plateforme --------------------------
      { path: 'plateforme', pathMatch: 'full', redirectTo: 'plateforme/tableau-bord' },
      {
        path: 'plateforme/tableau-bord',
        loadComponent: () => import('./pages/plateforme/tableau-bord-plateforme').then((m) => m.TableauBordPlateformeComponent),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Tableau de bord — Nova'
      },
      {
        path: 'plateforme/entreprises',
        loadComponent: () => import('./pages/plateforme/plateforme').then((m) => m.Plateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Entreprises — Nova'
      },
      {
        path: 'plateforme/journal',
        loadComponent: () => import('./pages/plateforme/journal-plateforme').then((m) => m.JournalPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: "Journal d'audit — Nova"
      },
      {
        path: 'plateforme/notifications',
        loadComponent: () => import('./pages/plateforme/notifications-plateforme').then((m) => m.NotificationsPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Notifications — Nova'
      },
      {
        path: 'plateforme/whatsapp',
        loadComponent: () => import('./pages/plateforme/whatsapp-plateforme').then((m) => m.WhatsAppPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'WhatsApp — Nova'
      },
      {
        path: 'plateforme/utilisateurs',
        loadComponent: () => import('./pages/plateforme/utilisateurs-plateforme').then((m) => m.UtilisateursPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Utilisateurs — Nova'
      },
      {
        path: 'plateforme/parametrage',
        loadComponent: () => import('./pages/plateforme/parametres-plateforme').then((m) => m.ParametresPlateformeComponent),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Parametrage — Nova'
      },
      {
        path: 'plateforme/reversements',
        loadComponent: () => import('./pages/plateforme/reversements-plateforme').then((m) => m.ReversementsPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Reversements Marketplace — Nova'
      },
      {
        path: 'plateforme/fetes',
        loadComponent: () => import('./pages/plateforme/fetes-plateforme').then((m) => m.FetesPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Décors de fête — Nova'
      },
      { path: 'plateforme/maintenance', pathMatch: 'full', redirectTo: 'plateforme/maintenance/maintenances' },
      {
        path: 'plateforme/maintenance/:vue',
        loadComponent: () => import('./pages/plateforme/maintenance-plateforme').then((m) => m.ConsoleMaintenance),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Maintenance — Nova'
      },
      { path: 'plateforme/abonnements', pathMatch: 'full', redirectTo: 'plateforme/abonnements/paiements' },
      {
        path: 'plateforme/abonnements/:vue',
        loadComponent: () => import('./pages/plateforme/abonnements-plateforme').then((m) => m.AbonnementsPlateforme),
        canActivate: [roleGuard('SUPER_ADMIN')],
        title: 'Abonnements — Nova'
      },
      {
        path: 'abonnement',
        canMatch: [serviceEnLigneGuard],
        loadComponent: () => import('./pages/abonnement/mon-abonnement').then((m) => m.MonAbonnement),
        canActivate: [entrepriseGuard, roleGuard('ADMIN')],
        title: 'Mon abonnement — Nova'
      }
    ]
  },
  { path: '**', redirectTo: '' }
];
