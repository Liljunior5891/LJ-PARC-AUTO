import { MotifsFete } from '../shared/fete/motifs-fete';
import { Component, DestroyRef, ElementRef, afterNextRender, computed, inject, viewChild } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';
import { SocieteService } from '../core/services/societe.service';
import { ClocheNotifications } from '../shared/cloche-notifications';
import { IconeDemandesEnLigne } from '../shared/icone-demandes-en-ligne';
import { VerrouService } from '../core/services/verrou.service';
import { VerrouCaisse } from './verrou-caisse';
import { EtatHorsLigneAgences } from './etat-hors-ligne-agences';
import { BonsAImprimer } from './bons-a-imprimer';
import { SansCaisse } from './sans-caisse';
import { AffichageCaisseService } from '../core/services/affichage-caisse.service';
import { NotificationsPdv } from './notifications-pdv';
import { AlertesPdv } from './alertes-pdv';
import { PanneauCompte } from './panneau-compte';
import { activerDefilementTableaux } from '../shared/defilement-tableaux';
import { LieuxService } from '../core/services/lieux.service';
import { OptionsPdvService } from '../core/services/options-pdv.service';
import { environment } from '../../environments/environment';
import { BandeauAbonnement } from '../shared/bandeau-abonnement';
import { BandeauMaintenance } from '../shared/bandeau-maintenance';
import { CaisseAffectee } from './caisse-affectee';
import { MenuCompte } from './menu-compte';
import { NavigationMenu } from './navigation-menu';
import { OngletsAutorises } from './onglets-autorises';
import { PageAffichee } from './page-affichee';
import { PleinEcran } from './plein-ecran';
import { VerrouInactivite } from './verrou-inactivite';

@Component({
  selector: 'app-shell',
  host: { '(document:click)': 'clicDocument($event)' },
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ClocheNotifications, EtatHorsLigneAgences, IconeDemandesEnLigne, VerrouCaisse, SansCaisse, NotificationsPdv, AlertesPdv, PanneauCompte, BonsAImprimer, MotifsFete, BandeauAbonnement, BandeauMaintenance],
  providers: [CaisseAffectee, MenuCompte, NavigationMenu, OngletsAutorises, PageAffichee, PleinEcran, VerrouInactivite],
  templateUrl: './shell.html',
  styleUrl: './shell.scss'
})
export class Shell {
  private readonly auth = inject(AuthService);
  private readonly societeService = inject(SocieteService);
  private readonly lieux = inject(LieuxService);
  private readonly optionsPdv = inject(OptionsPdvService);

  readonly caisse = inject(CaisseAffectee);
  readonly compte = inject(MenuCompte);
  readonly menu = inject(NavigationMenu);
  readonly autorises = inject(OngletsAutorises);
  readonly page = inject(PageAffichee);
  readonly ecran = inject(PleinEcran);
  readonly garde = inject(VerrouInactivite);
  readonly verrou = inject(VerrouService);
  /** Menu replie et theme de l'ecran de caisse, retenus sur ce poste. */
  readonly affichageCaisse = inject(AffichageCaisseService);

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
  /** Pastille du travail hors ligne des agences (caissiers et superviseurs). */
  readonly agencesHorsLigne = !this.estPoste && this.auth.peutUtiliser('AGENCES')
    && this.auth.aRole('CAISSIER_AGENCE', 'SUPERVISEUR_AGENCE', 'ADMIN');
  /** Sons et messages du point de vente : commandes a valider, bons, plats prets, caisse ouverte. */
  readonly notificationsPdv = this.auth.peutUtiliser('POINT_DE_VENTE')
    && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR', 'PREPARATEUR', 'MAGASINIER', 'ASSOCIE');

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

  private readonly contenu = viewChild.required<ElementRef<HTMLElement>>('contenu');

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
    // Les ecrans de retrait et de transfert n'apparaissent qu'avec un entrepot.
    if (this.auth.estMateriaux() && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'MAGASINIER')) {
      this.lieux.chargerEtat();
    }
    // Options du point de vente (associes, circuit des especes) : elles montrent ou cachent des ecrans.
    if (this.auth.aModule('POINT_DE_VENTE') && this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER', 'SERVEUR', 'ASSOCIE')) {
      this.optionsPdv.charger();
    }
    afterNextRender(() => activerDefilementTableaux(this.contenu().nativeElement, destroyRef));
    // Rechargee a chaque ouverture : la session precedente du navigateur
    // pouvait appartenir a une autre entreprise.
    this.societeService.identite.set(null);
    if (!this.estSuperAdmin) {
      this.societeService.chargerIdentite().subscribe({ error: () => undefined });
    }
  }

  /** Un clic ailleurs referme les menus ouverts. */
  clicDocument(evenement: MouseEvent): void {
    // Menus « ⋯ » des tableaux : un clic ailleurs, ou sur une de leurs actions, les referme.
    const cible = evenement.target as HTMLElement | null;
    const surResume = cible?.closest?.('details.menu-plus > summary');
    document.querySelectorAll<HTMLDetailsElement>('details.menu-plus[open]').forEach((d) => {
      if (!surResume || !d.contains(cible)) {
        d.open = false;
      }
    });
    this.compte.fermerSiAilleurs(cible);
  }

  deconnexion(): void {
    this.compte.menuCompte.set(false);
    this.verrou.verrouiller();
    if (document.fullscreenElement) {
      void document.exitFullscreen();
    }
    this.auth.logout();
  }
}
