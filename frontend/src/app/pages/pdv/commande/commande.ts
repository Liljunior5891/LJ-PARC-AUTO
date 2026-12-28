import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, ElementRef, OnInit, effect, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { LIBELLES_STATUT_LIGNE } from '../../../core/models/restauration';
import { AffichageCaisseService } from '../../../core/services/affichage-caisse.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { PdvService } from '../../../core/services/pdv.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { SocieteService } from '../../../core/services/societe.service';
import { BandeauSession } from '../../../shared/bandeau-session';
import { BoutonEspeces } from '../../../shared/bouton-especes';
import { ChoixSejour } from '../../../shared/choix-sejour';
import { FinDeSaisie, LecteurDouchette, normaliserCodeBarres } from '../../../shared/code-barres';
import { Modale } from '../../../shared/modale';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { BoutonRemise } from '../../../shared/tresorerie-pdv';
import { AutresCommandes } from './autres-commandes';
import { BonsCommande } from './bons-commande';
import { CartePlats } from './carte-plats';
import { CommandeOuverte } from './commande-ouverte';
import { MODES_PAR_TOUCHE, ReglementCommande } from './reglement-commande';
import { SaisiePlats } from './saisie-plats';
import { ServiceSalle } from './service-salle';
import { TableCommande } from './table-commande';

/** Consignes proposees en un geste pour la cuisine ou le bar. */
const CONSIGNES = ['Sans piment', 'Peu pimente', 'Bien cuit', 'A point', 'Sans glace', 'Bien frais', 'A emporter'];

const RAFRAICHISSEMENT_MS = 8000;

/**
 * Caisse du bar, du restaurant ou du cafe : la prise de commande d'une table,
 * pensee pour la tablette du serveur.
 * <p>
 * En haut les categories, au centre les plats en photo, a droite la table et
 * sa commande, en bas les autres commandes en cours pour passer de l'une a
 * l'autre. Un geste sur un plat l'ajoute en attente ; le serveur transmet sa
 * commande a la caisse, et seule la caisse l'envoie en preparation, d'un coup
 * les plats a la cuisine et les boissons au bar. L'addition
 * s'imprime pour la table et se regle en une fois ou par convive.
 * <p>
 * Sans commande dans l'adresse, l'ecran sert de caisse au comptoir : le premier
 * article choisi ouvre une commande sans table. L'encaissement exige une
 * session de caisse ouverte par un gerant ; les commandes se prennent et
 * partent en preparation meme caisse fermee.
 */
@Component({
  selector: 'app-commande-pdv',
  host: { '(document:keydown.escape)': 'autres.tiroir.set(false)', '(document:keydown)': 'captureDouchette($event)' },
  imports: [SaisieNombre, DatePipe, DecimalPipe, FormsModule, RouterLink, Modale, BandeauSession, BoutonEspeces, BoutonRemise, ChoixSejour],
  providers: [AutresCommandes, BonsCommande, CartePlats, CommandeOuverte, ReglementCommande, SaisiePlats, ServiceSalle, TableCommande, NoteDeChambreCaisse],
  templateUrl: './commande.html',
  // Meme presentation que la caisse boutique : ses styles s'ajoutent a ceux du restaurant.
  styleUrls: ['./commande.scss', '../caisse/caisse.scss']
})
export class CommandePdv implements OnInit {
  private readonly service = inject(RestaurationService);
  private readonly pdv = inject(PdvService);
  private readonly auth = inject(AuthService);
  private readonly societeService = inject(SocieteService);
  /** Coupure du reseau : le comptoir propose la caisse hors ligne (memes copies du catalogue). */
  readonly horsLigne = inject(PdvHorsLigneService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly chambre = inject(NoteDeChambreCaisse);
  /** Impression automatique du recu, reglee par poste comme a la caisse boutique. */
  readonly affichage = inject(AffichageCaisseService);
  // Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune
  private readonly sessions = inject(SessionTravailService);
  readonly autres = inject(AutresCommandes);
  readonly impressions = inject(BonsCommande);
  readonly carte = inject(CartePlats);
  readonly courante = inject(CommandeOuverte);
  readonly reglement = inject(ReglementCommande);
  readonly saisie = inject(SaisiePlats);
  readonly salle = inject(ServiceSalle);
  readonly place = inject(TableCommande);

  readonly libellesStatut = LIBELLES_STATUT_LIGNE;
  readonly consignes = CONSIGNES;
  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');

  /** Le serveur prend et suit ses commandes ; l'encaissement, l'addition et les especes sont a la caisse. */
  readonly peutEncaisser = this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER');

  readonly maintenant = signal(Date.now());

  /** Sur telephone, une seule vue a la fois : la carte des plats ou la commande. */
  readonly vueMobile = signal<'carte' | 'commande'>('carte');

  private readonly champRechercheTiroir = viewChild<ElementRef<HTMLInputElement>>('rechercheTiroir');
  private readonly champRecu = viewChild<ElementRef<HTMLInputElement>>('champRecu');
  private readonly boutonContinuer = viewChild<ElementRef<HTMLButtonElement>>('continuer');

  /** Article refuse a l'ouverture de cette vente au comptoir : l'ecran precedent transmet le message. */
  private refus: string | null = this.router.getCurrentNavigation()?.extras.state?.['refus'] ?? null;

  constructor() {
    // Le montant recu est pret a etre retape ; sur telephone, le clavier ne surgit pas tout seul.
    effect(() => {
      this.reglement.mode();
      if (this.champRecu() && window.matchMedia('(min-width: 821px)').matches) {
        setTimeout(() => this.champRecu()?.nativeElement.select());
      }
    });
    // Entree ferme l'ecran du paiement, comme « Client suivant » a la boutique.
    effect(() => {
      if (this.boutonContinuer()) {
        setTimeout(() => this.boutonContinuer()?.nativeElement.focus(), 50);
      }
    });
  }

  ngOnInit(): void {
    this.chambre.charger(() => {
      const nom = this.courante.id === 0 ? this.chambre.nomDemande(this.route.snapshot.queryParamMap.get('sejour')) : null;
      this.saisie.clientComptoir = nom ?? this.saisie.clientComptoir;
    });
    // Sans le bandeau de caisse (serveur), l'etat de la caisse se lit ici.
    if (!this.peutEncaisser) {
      this.sessions.rafraichir();
    }
    // Passer d'une commande a l'autre par le bandeau du bas reutilise l'ecran.
    this.route.paramMap.subscribe((params) => {
      this.courante.id = Number(params.get('id') ?? 0);
      this.courante.commande.set(this.courante.id === 0 ? this.courante.nouvelleVente() : null);
      this.courante.erreur.set(this.refus);
      this.refus = null;
      this.courante.information.set(null);
      this.saisie.clientComptoir = '';
      this.courante.charger();
      this.autres.chargerEnCours();
    });
    this.horsLigne.demarrer();
    // Copies gardees sur l'appareil pour la caisse hors ligne, et son ecran charge d'avance.
    this.horsLigne.avecCopie('catalogue', this.pdv.catalogueCaisse()).subscribe({ next: (a) => this.carte.articles.set(a) });
    this.horsLigne.avecCopie('categories', this.pdv.categories())
      .subscribe({ next: (c) => this.carte.categories.set(c.filter((x) => x.actif)) });
    // Sans elles la commande se prend quand meme, avec une consigne ecrite.
    this.service.options().subscribe({ next: (g) => this.carte.groupesOptions.set(g), error: () => undefined });
    this.horsLigne.avecCopie('societe', this.societeService.lire()).subscribe({ error: () => undefined });
    void import('../caisse/caisse').catch(() => undefined);
    // La cuisine fait avancer les lignes : la commande se relit regulierement.
    const minuterie = setInterval(() => {
      this.maintenant.set(Date.now());
      if (!this.courante.occupe() && !this.reglement.paiement()) {
        this.courante.charger();
        this.autres.chargerEnCours();
      }
    }, RAFRAICHISSEMENT_MS);
    this.destroyRef.onDestroy(() => {
      clearInterval(minuterie);
      this.finDeSaisie.arreter();
      this.douchette.arreter();
    });
  }

  depuis(date?: string): string {
    if (!date) {
      return '';
    }
    const minutes = Math.max(0, Math.floor((this.maintenant() - new Date(date).getTime()) / 60000));
    return minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
  }

  ouvrirTiroir(): void {
    this.autres.chargerEnCours();
    this.autres.rechercheCommandes.set('');
    this.autres.tiroir.set(true);
    setTimeout(() => this.champRechercheTiroir()?.nativeElement.focus());
  }

  /** Entree dans la recherche : on ouvre la premiere commande trouvee. */
  ouvrirPremiere(): void {
    const premiere = this.autres.groupesCommandes()[0]?.commandes[0];
    if (premiere) {
      this.autres.tiroir.set(false);
      void this.router.navigate(['/pdv/commandes', premiere.id]);
    }
  }

  /** Douchette sans Entree : le code complet dans la recherche passe a la commande. */
  private readonly finDeSaisie = new FinDeSaisie(() => this.ajouterSiCodeComplet());

  /** Lectures faites alors que le focus n'est pas dans la recherche. */
  private readonly douchette = new LecteurDouchette((code, parEntree) => {
    this.carte.recherche.set(code);
    if (parEntree) {
      this.valider();
    } else {
      this.ajouterSiCodeComplet();
    }
  });

  captureDouchette(e: KeyboardEvent): void {
    const fenetreOuverte = this.autres.tiroir() || this.reglement.paiement() || this.place.reglages() ||
      this.saisie.ligneNote() !== null || this.place.transfert() !== null;
    // Comme a la caisse boutique : F9 ouvre puis valide l'encaissement, F6/F7/F8 choisissent le moyen.
    const modeTouche = MODES_PAR_TOUCHE[e.key];
    if (this.reglement.dernierTicket() && (e.key === 'F9' || e.key === 'Escape')) {
      e.preventDefault();
      this.reglement.fermerTicket();
      return;
    }
    if (this.reglement.paiement() && (e.key === 'F9' || modeTouche)) {
      e.preventDefault();
      if (modeTouche) {
        this.reglement.choisirMode(modeTouche);
      } else {
        void this.reglement.encaisser();
      }
      return;
    }
    if (!fenetreOuverte && !this.reglement.dernierTicket() && (e.key === 'F9' || modeTouche)) {
      e.preventDefault();
      if (this.peutEncaisser && this.courante.ouverte() && this.courante.encaissable() && (this.courante.commande()?.resume.resteAPayer ?? 0) > 0) {
        this.reglement.ouvrirPaiement(modeTouche ?? 'ESPECES');
      }
      return;
    }
    this.douchette.touche(e, !fenetreOuverte);
  }

  saisir(valeur: string): void {
    this.carte.recherche.set(valeur);
    this.finDeSaisie.relancer();
  }

  /** Ajoute l'article dont le code-barres est exactement dans la recherche. */
  private ajouterSiCodeComplet(): boolean {
    const valeur = normaliserCodeBarres(this.carte.recherche());
    const article = valeur.length >= 4 ? this.carte.articles().find((a) => a.codeBarres === valeur) : undefined;
    if (!article) {
      return false;
    }
    this.saisie.ajouter(article);
    this.carte.recherche.set('');
    return true;
  }

  /** Entree dans la recherche : un code-barres exact, ou le seul article filtre. */
  valider(): void {
    this.finDeSaisie.arreter();
    if (this.ajouterSiCodeComplet()) {
      return;
    }
    const filtres = this.carte.articlesAffiches();
    if (filtres.length === 1) {
      this.saisie.ajouter(filtres[0]);
      this.carte.recherche.set('');
    } else if (filtres.length === 0 && normaliserCodeBarres(this.carte.recherche()).length >= 4) {
      this.courante.erreur.set(`Aucun article pour « ${normaliserCodeBarres(this.carte.recherche())} »`);
    }
  }
}
