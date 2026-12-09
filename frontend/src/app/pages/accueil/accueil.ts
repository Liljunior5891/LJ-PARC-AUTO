import { Component, HostListener, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { environment } from '../../../environments/environment';
import { AuthService } from '../../core/auth/auth.service';
import { CodeModule } from '../../core/models/models';
import { ModuleCatalogue } from '../../core/models/plateforme';
import { PlateformeService } from '../../core/services/plateforme.service';
import { Apparition } from '../../shared/apparition';
import { IconeTrait } from '../../shared/icone-trait';

/** Les quatre couleurs de la barre du logo Nova. */
type Teinte = 'jaune' | 'vert' | 'bleu' | 'rouge' | 'spectre';

/** Ce que la page raconte d'un module ; le catalogue de l'API dit s'il est disponible. */
interface FicheModule {
  code: CodeModule;
  nom: string;
  icone: string;
  teinte: Teinte;
  accroche: string;
  pourQui: string;
  points: string[];
}

interface Offre {
  nom: string;
  prix: string;
  mention: string;
  points: string[];
  action: string;
  vedette?: boolean;
}

/**
 * Page publique de Nova, construite sur la charte du logo : fond noir, lettres
 * blanches et barre jaune, vert, bleu, rouge. Chaque module prend l'une de ces
 * couleurs, ce qui relie la page au logo.
 * <p>
 * Les modules affiches et leur disponibilite viennent de l'API ; si elle ne
 * repond pas, la page reste complete avec les fiches locales. Aucun chiffre de
 * clientele n'est annonce : seulement ce qui decrit le produit.
 */
@Component({
  selector: 'app-accueil',
  imports: [RouterLink, Apparition, IconeTrait],
  templateUrl: './accueil.html',
  styleUrl: './accueil.scss'
})
export class Accueil implements OnInit, OnDestroy {
  private readonly service = inject(PlateformeService);
  private readonly auth = inject(AuthService);

  readonly nomPlateforme = environment.nomPlateforme;
  readonly annee = new Date().getFullYear();

  readonly connecte = this.auth.connecte;
  readonly accueilConnecte = () => this.auth.pageAccueil();

  readonly menuOuvert = signal(false);
  /** L'entete devient opaque des que la page defile. */
  readonly defile = signal(false);
  /** Le visiteur peut arreter le bandeau defilant et les cartes qui flottent (WCAG 2.2.2). */
  readonly animationsEnPause = signal(false);

  readonly fiches: FicheModule[] = [
    {
      code: 'GESTION_PARC',
      nom: 'Gestion de parc',
      icone: 'camion',
      teinte: 'bleu',
      accroche: 'Vos véhicules, leurs coûts et leurs trajets, au même endroit.',
      pourQui: 'Transport, location, logistique, BTP',
      points: [
        'Carte GPS en temps réel, trajets et alertes de vitesse',
        'Recettes, carburant et entretiens rattachés à chaque véhicule',
        'Marge et coût au kilomètre calculés pour vous',
        'Chauffeurs, contrats de location, missions et livraisons',
        'Documents avec échéances : assurance, visite technique…',
        'Factures, règlements et rapports PDF'
      ]
    },
    {
      code: 'POINT_DE_VENTE',
      nom: 'Point de vente',
      icone: 'recu',
      teinte: 'jaune',
      accroche: 'Une caisse rapide, un stock juste, même sans connexion.',
      pourQui: 'Boutique, restaurant, commerce général',
      points: [
        'Caisse au comptoir : douchette, panier, reçu',
        'Vente hors ligne : la caisse continue quand internet coupe',
        'Stock par magasin, réceptions, inventaires et transferts',
        'Restaurant : plan de salle, cuisine et commande par QR',
        'Clients à crédit, devis et factures A4',
        'Ouverture et fermeture de caisse avec billettage'
      ]
    },
    {
      code: 'MARKETPLACE',
      nom: 'Marketplace',
      icone: 'panier',
      teinte: 'rouge',
      accroche: 'Votre boutique en ligne, ouverte en quelques minutes.',
      pourQui: 'Tout vendeur de produits ou de locations',
      points: [
        'Vitrine en ligne avec un lien à partager',
        'Place de marché commune à toutes les entreprises Nova',
        'Paiement au retrait, à la livraison ou par mobile money',
        'Achat sans compte, avec un lien de suivi pour le client',
        'Location de véhicules : demandes à accepter ou refuser'
      ]
    },
    {
      code: 'AGENCES',
      nom: 'Agences multiservices',
      icone: 'banque',
      teinte: 'vert',
      accroche: 'Cash et virtuel suivis au franc près, agence par agence.',
      pourQui: 'Mobile money, transfert d’argent, services financiers',
      points: [
        'Plusieurs agences, centralisées chez l’administrateur',
        'Mobile money, transferts, cartes prépayées',
        'Soldes tirés d’un registre que personne ne peut modifier',
        'Trésorerie par agence et pour toute l’entreprise',
        'Droits du superviseur et du caissier, journal d’audit'
      ]
    },
    {
      code: 'PRESENCE',
      nom: 'Gestion de présence',
      icone: 'horloge',
      teinte: 'spectre',
      accroche: 'Le pointage qu’on ne peut pas faire pour un collègue.',
      pourQui: 'Toute équipe, sur un ou plusieurs sites',
      points: [
        'QR code qui change toutes les 30 secondes',
        'Position GPS contrôlée autour du lieu de travail',
        'Retards, absents et ponctualité du jour en direct',
        'Pointage au téléphone ou sur une tablette borne',
        'Historique consultable par l’employé avec son PIN'
      ]
    }
  ];

  /** Disponibilite annoncee par l'API ; vide tant qu'elle n'a pas repondu. */
  private readonly catalogue = signal<ModuleCatalogue[]>([]);

  readonly selection = signal<CodeModule>('GESTION_PARC');
  readonly ficheActive = computed(() => this.fiches.find((f) => f.code === this.selection()) ?? this.fiches[0]);

  /** Metiers du bandeau defilant et leur icone (voir icone-trait.ts). */
  readonly secteurs = [
    { nom: 'Transport', icone: 'camion' },
    { nom: 'Location', icone: 'cle' },
    { nom: 'Logistique', icone: 'colis' },
    { nom: 'BTP', icone: 'casque' },
    { nom: 'Boutique', icone: 'sac' },
    { nom: 'Restaurant', icone: 'couverts' },
    { nom: 'Distribution', icone: 'entrepot' },
    { nom: 'Mobile money', icone: 'telephone' },
    { nom: 'Transfert d’argent', icone: 'transfert' },
    { nom: 'Commerce général', icone: 'magasin' }
  ];

  readonly etapes = [
    { numero: '01', teinte: 'jaune', titre: 'Créez votre espace', texte: 'Nom de l’entreprise, e-mail, mot de passe. Une minute, aucune installation.' },
    { numero: '02', teinte: 'vert', titre: 'Activez vos modules', texte: 'Choisissez ce dont vous avez besoin, ajoutez-en d’autres quand vous grandissez.' },
    { numero: '03', teinte: 'bleu', titre: 'Invitez votre équipe', texte: 'Gérant, caissier, chauffeur… chacun ne voit que ce qui le concerne.' },
    { numero: '04', teinte: 'rouge', titre: 'Pilotez avec vos chiffres', texte: 'Ventes, dépenses, marge et alertes : tout se met à jour en temps réel.' }
  ];

  readonly atouts = [
    { icone: 'horsLigne', titre: 'Fonctionne hors ligne', texte: 'La caisse continue de vendre quand la connexion coupe, puis se synchronise.' },
    { icone: 'telephone', titre: 'Sur téléphone et tablette', texte: 'Installez Nova comme une application, sans passer par un store.' },
    { icone: 'portefeuille', titre: 'Pensé mobile money', texte: 'Paiements et opérations mobile money intégrés là où vous en avez besoin.' },
    { icone: 'cadenas', titre: 'Données cloisonnées', texte: 'Chaque entreprise a son espace isolé ; chaque action sensible est tracée.' },
    { icone: 'message', titre: 'Alertes WhatsApp', texte: 'Recevez les événements importants là où vous les lisez vraiment.' },
    { icone: 'blocs', titre: 'Modules à la carte', texte: 'Activez ou retirez un module à tout moment ; vos données restent.' }
  ];

  readonly offres: Offre[] = [
    {
      nom: 'Découverte',
      prix: 'Gratuit',
      mention: 'pour démarrer',
      points: ['1 module au choix', 'Jusqu’à 3 utilisateurs', 'Données isolées et sauvegardées', 'Assistance par e-mail'],
      action: 'Commencer'
    },
    {
      nom: 'Pro',
      prix: 'Par module',
      mention: 'payez ce que vous utilisez',
      points: ['Utilisateurs illimités', 'Toutes les fonctions du module', 'Rapports PDF et exports', 'Paiement par mobile money', 'Assistance prioritaire'],
      action: 'Essayer maintenant',
      vedette: true
    },
    {
      nom: 'Entreprise',
      prix: 'Sur devis',
      mention: 'plusieurs modules',
      points: ['Tous les modules disponibles', 'Accompagnement à la prise en main', 'Reprise de vos données', 'Interlocuteur dédié'],
      action: 'Nous contacter'
    }
  ];

  readonly questions = [
    { q: 'Dois-je installer quelque chose ?', r: 'Non. Nova s’ouvre dans le navigateur, sur ordinateur, tablette ou téléphone. Vous pouvez aussi l’installer comme une application depuis la page.' },
    { q: 'Que se passe-t-il si internet coupe ?', r: 'La caisse du point de vente continue d’encaisser en espèces. Les ventes sont envoyées automatiquement dès que la connexion revient.' },
    { q: 'Puis-je commencer avec un seul module ?', r: 'Oui. Vous activez un module au départ et en ajoutez d’autres plus tard, sans perdre vos données ni changer de compte.' },
    { q: 'Mes données sont-elles visibles par d’autres entreprises ?', r: 'Non. Chaque entreprise dispose d’un espace isolé, et chaque utilisateur ne voit que ce que son rôle lui permet.' },
    { q: 'Comment payer l’abonnement ?', r: 'Par mobile money ou par virement déclaré, depuis votre espace. Vous gardez l’accès en lecture si un paiement tarde.' }
  ];

  readonly questionOuverte = signal<number | null>(0);

  ngOnInit(): void {
    this.service.cataloguePublic().subscribe({
      next: (modules) => this.catalogue.set(modules),
      error: () => undefined
    });
    window.addEventListener('scroll', this.surDefilement, { passive: true });
    this.surDefilement();
    // Page sombre : barres de defilement et controles natifs sombres aussi.
    document.documentElement.style.colorScheme = 'dark';
  }

  ngOnDestroy(): void {
    window.removeEventListener('scroll', this.surDefilement);
    document.documentElement.style.colorScheme = '';
  }

  @HostListener('document:keydown.escape')
  fermerMenu(): void {
    if (!this.menuOuvert()) return;
    this.menuOuvert.set(false);
    document.querySelector<HTMLElement>('.burger')?.focus();
  }

  basculerAnimations(): void {
    this.animationsEnPause.update((p) => !p);
  }

  /** Fleches, Debut et Fin deplacent la selection entre les onglets des modules. */
  clavierOnglets(evenement: KeyboardEvent): void {
    const i = this.fiches.findIndex((f) => f.code === this.selection());
    const n = this.fiches.length;
    const cible =
      evenement.key === 'ArrowRight' || evenement.key === 'ArrowDown' ? (i + 1) % n
      : evenement.key === 'ArrowLeft' || evenement.key === 'ArrowUp' ? (i - 1 + n) % n
      : evenement.key === 'Home' ? 0
      : evenement.key === 'End' ? n - 1
      : -1;
    if (cible < 0) return;
    evenement.preventDefault();
    const code = this.fiches[cible].code;
    this.choisir(code);
    document.getElementById('onglet-' + code)?.focus();
  }

  /** Vrai si l'API annonce le module en preparation ; sans reponse, on ne promet rien de plus. */
  bientot(code: CodeModule): boolean {
    const m = this.catalogue().find((c) => c.code === code);
    return !!m && !m.disponible;
  }

  choisir(code: CodeModule): void {
    this.selection.set(code);
  }

  basculerQuestion(i: number): void {
    this.questionOuverte.update((o) => (o === i ? null : i));
  }

  basculerMenu(): void {
    this.menuOuvert.update((ouvert) => !ouvert);
  }

  private readonly surDefilement = (): void => {
    this.defile.set(window.scrollY > 12);
  };
}
