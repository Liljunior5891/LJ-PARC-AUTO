import { DatePipe, DecimalPipe } from '@angular/common';
import { ChoixSejour } from '../../../shared/choix-sejour';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { Component, DestroyRef, ElementRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { switchMap } from 'rxjs';
import {
  ArticlePdv,
  CategoriePdv,
  ModePaiementPdv,
  Ticket
} from '../../../core/models/pdv';
import {
  CommandeDetail,
  CommandeResume,
  GroupeOptions,
  LIBELLES_STATUT_LIGNE,
  LigneCommande,
  OptionChoisie,
  TablePlan
} from '../../../core/models/restauration';
import { PdvService } from '../../../core/services/pdv.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SocieteService } from '../../../core/services/societe.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { BandeauSession } from '../../../shared/bandeau-session';
import { BoutonEspeces } from '../../../shared/bouton-especes';
import { BoutonRemise } from '../../../shared/tresorerie-pdv';
import { Modale } from '../../../shared/modale';
import { OperationService } from '../../../core/operation/operation.service';
import { FinDeSaisie, LecteurDouchette, normaliserCodeBarres } from '../../../shared/code-barres';
import { imprimerAddition, imprimerTicket } from '../../../shared/ticket-pdv';
import { imprimerBonsCuisine } from '../../../shared/bon-cuisine';
import { ImpressionService } from '../../../core/services/impression.service';
import { TravailImpression } from '../../../core/models/restauration';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { erreurReseau } from '../../../core/services/agences-hors-ligne.service';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { AffichageCaisseService } from '../../../core/services/affichage-caisse.service';

/** Consignes proposees en un geste pour la cuisine ou le bar. */
const CONSIGNES = ['Sans piment', 'Peu pimente', 'Bien cuit', 'A point', 'Sans glace', 'Bien frais', 'A emporter'];

const BILLETS = [500, 1000, 2000, 5000, 10000];
const MODES_PAR_TOUCHE: Record<string, ModePaiementPdv> = { F6: 'ESPECES', F7: 'MOBILE_MONEY', F8: 'CARTE' };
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
  host: { '(document:keydown.escape)': 'tiroir.set(false)', '(document:keydown)': 'captureDouchette($event)' },
  imports: [SaisieNombre, DatePipe, DecimalPipe, FormsModule, RouterLink, Modale, BandeauSession, BoutonEspeces, BoutonRemise, ChoixSejour],
  providers: [NoteDeChambreCaisse],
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

  readonly libellesStatut = LIBELLES_STATUT_LIGNE;
  readonly consignes = CONSIGNES;
  readonly chambre = inject(NoteDeChambreCaisse);
  readonly modes = this.chambre.modes;
  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');
  /** Le serveur prend et suit ses commandes ; l'encaissement, l'addition et les especes sont a la caisse. */
  readonly peutEncaisser = this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER');
  /** Seule la caisse envoie en preparation ; le serveur lui transmet ses commandes. */
  readonly peutEnvoyer = this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER');

  readonly commande = signal<CommandeDetail | null>(null);
  private readonly impression = inject(ImpressionService);
  /** Bons de preparation imprimes pour cette commande (caisse seulement). */
  readonly bons = signal<TravailImpression[]>([]);
  private bonsDe: string | null = null;
  readonly libellesBon: Record<TravailImpression['type'], string> = {
    BON: 'Bon', ANNULATION: 'Annulation', DUPLICATA: 'Duplicata', TEST: 'Essai'
  };
  readonly articles = signal<ArticlePdv[]>([]);
  readonly categories = signal<CategoriePdv[]>([]);
  readonly categorieChoisie = signal<number | null>(null);
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly information = signal<string | null>(null);
  readonly occupe = signal(false);
  readonly maintenant = signal(Date.now());
  /** Les autres commandes en cours, en bas de l'ecran. */
  readonly enCours = signal<CommandeResume[]>([]);
  /** Sur telephone, une seule vue a la fois : la carte des plats ou la commande. */
  readonly vueMobile = signal<'carte' | 'commande'>('carte');
  readonly nombreLignes = computed(() =>
    (this.commande()?.lignes ?? []).filter((l) => l.statut !== 'ANNULEE').length
  );

  // Panneau des commandes en cours
  readonly tiroir = signal(false);
  readonly rechercheCommandes = signal('');
  readonly filtreCommandes = signal<'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'>('toutes');
  readonly filtres: { valeur: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'; libelle: string }[] = [
    { valeur: 'toutes', libelle: 'Toutes' },
    { valeur: 'urgentes', libelle: 'A traiter' },
    { valeur: 'salle', libelle: 'En salle' },
    { valeur: 'comptoir', libelle: 'Comptoir' },
    // Point de vente avec Marketplace seulement.
    ...(this.auth.aModule('MARKETPLACE') ? [{ valeur: 'en-ligne' as const, libelle: 'En ligne' }] : [])
  ];
  private readonly champRechercheTiroir = viewChild<ElementRef<HTMLInputElement>>('rechercheTiroir');

  /** Cuissons et supplements regles par le gerant. */
  readonly groupesOptions = signal<GroupeOptions[]>([]);
  // Options et consigne : d'une ligne en attente, ou d'un plat pas encore ajoute (sans ligne)
  readonly ligneNote = signal<{ ligne?: LigneCommande; articleId: number; libelle: string } | null>(null);
  readonly options = signal<OptionChoisie[]>([]);
  note = '';

  // Transfert, couverts, annulation
  readonly transfert = signal<TablePlan[] | null>(null);
  /** La table choisie se joint a la commande, au lieu de la recevoir. */
  readonly reunion = signal(false);
  readonly reglages = signal(false);
  couverts: number | null = null;

  // Encaissement
  readonly paiement = signal(false);
  readonly parConvive = signal(false);
  /** Quantite reglee par ligne, en partage par convive. */
  readonly parts = signal<Record<number, number>>({});
  readonly mode = signal<ModePaiementPdv>('ESPECES');
  readonly montantRecu = signal<number | null>(null);
  readonly remise = signal(0);
  reference = '';
  readonly dernierTicket = signal<Ticket | null>(null);
  /** Impression automatique du recu, reglee par poste comme a la caisse boutique. */
  readonly affichage = inject(AffichageCaisseService);
  private readonly champRecu = viewChild<ElementRef<HTMLInputElement>>('champRecu');
  private readonly boutonContinuer = viewChild<ElementRef<HTMLButtonElement>>('continuer');

  // Vente au comptoir : pas encore de commande tant qu'aucun article n'est choisi
  readonly comptoir = signal(false);
  clientComptoir = '';

  // Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune
  private readonly sessions = inject(SessionTravailService);
  /** Confirmation des operations importantes (envoi, validation, deplacement, encaissement). */
  private readonly operation = inject(OperationService);
  readonly session = this.sessions.courante;
  /** Aucune caisse ouverte pour l'utilisateur : rien ne bouge en salle (le serveur le refuse aussi). */
  readonly salleFermee = computed(() => this.sessions.ouvertes()?.length === 0);

  private id = 0;
  /** Article refuse a l'ouverture de cette vente au comptoir : l'ecran precedent transmet le message. */
  private refus: string | null = this.router.getCurrentNavigation()?.extras.state?.['refus'] ?? null;

  readonly articlesAffiches = computed(() => {
    const motif = normaliserCodeBarres(this.recherche()).toLowerCase();
    const categorie = this.categorieChoisie();
    return this.articles().filter(
      (a) =>
        (categorie === null || a.categorieId === categorie) &&
        (!motif || a.nom.toLowerCase().includes(motif) || a.code.toLowerCase().includes(motif) ||
          (a.codeBarres ?? '').includes(motif))
    );
  });

  /** Nombre d'articles a la carte par categorie, affiche sur les cartes de categorie. */
  readonly parCategorie = computed(() => {
    const nombres = new Map<number, number>();
    for (const a of this.articles()) {
      if (a.categorieId) {
        nombres.set(a.categorieId, (nombres.get(a.categorieId) ?? 0) + 1);
      }
    }
    return nombres;
  });

  /** Quantite en attente d'envoi par article : la carte du plat affiche alors son compteur. */
  readonly quantitesAttente = computed(() => {
    const quantites = new Map<number, LigneCommande>();
    for (const l of this.enAttente()) {
      // Un plat a options se compose a chaque ajout : pas de compteur, qui ne saurait pas laquelle augmenter.
      if (!l.consigne && this.optionsDe(l.articleId).length === 0 && !quantites.has(l.articleId)) {
        quantites.set(l.articleId, l);
      }
    }
    return quantites;
  });

  optionsDe(articleId: number): GroupeOptions[] {
    const categorie = this.article(articleId)?.categorieId;
    return categorie ? this.groupesOptions().filter((g) => g.categorieIds.includes(categorie)) : [];
  }

  private readonly parArticle = computed(() => new Map(this.articles().map((a) => [a.id, a])));

  readonly enAttente = computed(() => this.commande()?.lignes.filter((l) => l.statut === 'BROUILLON') ?? []);
  /** Articles commandes par le client depuis le code QR, en attente de validation. */
  readonly proposees = computed(() => this.commande()?.lignes.filter((l) => l.statut === 'PROPOSEE') ?? []);
  readonly totalProposees = computed(() => this.proposees().reduce((s, l) => s + l.total, 0));
  /** Articles transmis par le serveur (et non commandes par le client) parmi ceux a valider. */
  readonly transmisParServeur = computed(() => this.proposees().some((l) => l.origine === 'SERVEUR'));
  readonly envoyees = computed(() =>
    (this.commande()?.lignes.filter((l) => l.statut !== 'BROUILLON' && l.statut !== 'PROPOSEE') ?? [])
      .slice()
      .sort((a, b) => (b.envoi ?? 0) - (a.envoi ?? 0) || a.id - b.id)
  );
  readonly pretes = computed(() => this.envoyees().filter((l) => l.statut === 'PRETE'));
  /** Articles partis en preparation et pas encore servis : la commande ne s'encaisse qu'une fois tout servi. */
  readonly nonServies = computed(() =>
    this.envoyees().filter((l) => !l.payee && (l.statut === 'A_PREPARER' || l.statut === 'EN_PREPARATION' || l.statut === 'PRETE'))
  );
  /** Encaissement possible : rien en attente d'envoi, tout servi, une caisse choisie. */
  readonly encaissable = computed(() => !!this.session() && this.enAttente().length === 0 && this.nonServies().length === 0);
  readonly aPayer = computed(() => this.envoyees().filter((l) => !l.payee && l.statut !== 'ANNULEE'));
  readonly totalAttente = computed(() => this.enAttente().reduce((s, l) => s + l.total, 0));
  readonly ouverte = computed(() => this.commande()?.resume.statut === 'OUVERTE');

  readonly montantAPayer = computed(() => {
    const base = this.parConvive()
      ? this.aPayer().reduce((s, l) => s + (this.parts()[l.id] ?? 0) * l.prixUnitaire, 0)
      : this.commande()?.resume.resteAPayer ?? 0;
    return Math.max(0, Math.round(base - (this.remise() || 0)));
  });
  readonly monnaie = computed(() => Math.max(0, (this.montantRecu() ?? 0) - this.montantAPayer()));
  readonly billets = computed(() => {
    const total = this.montantAPayer();
    const suggestions = new Set<number>([total, Math.ceil(total / 1000) * 1000]);
    BILLETS.filter((b) => b > total).forEach((b) => suggestions.add(b));
    return [...suggestions].filter((v) => v >= total).sort((a, b) => a - b).slice(0, 5);
  });
  /** Part de la somme due deja recue, pour la jauge de la fenetre d'encaissement. */
  readonly progression = computed(() =>
    this.montantAPayer() <= 0 ? 100 : Math.min(100, Math.round(((this.montantRecu() ?? 0) / this.montantAPayer()) * 100)));
  readonly paiementPossible = computed(
    () =>
      this.montantAPayer() > 0 &&
      (this.mode() !== 'ESPECES' || (this.montantRecu() ?? 0) >= this.montantAPayer()) &&
      (this.mode() !== 'CHAMBRE' || !!this.chambre.sejourId())
  );

  ngOnInit(): void {
    this.chambre.charger(() => {
      const nom = this.id === 0 ? this.chambre.nomDemande(this.route.snapshot.queryParamMap.get('sejour')) : null;
      this.clientComptoir = nom ?? this.clientComptoir;
    });
    // Sans le bandeau de caisse (serveur), l'etat de la caisse se lit ici.
    if (!this.peutEncaisser) {
      this.sessions.rafraichir();
    }
    // Passer d'une commande a l'autre par le bandeau du bas reutilise l'ecran.
    this.route.paramMap.subscribe((params) => {
      this.id = Number(params.get('id') ?? 0);
      this.comptoir.set(this.id === 0);
      this.commande.set(this.id === 0 ? this.nouvelleVente() : null);
      this.erreur.set(this.refus);
      this.refus = null;
      this.information.set(null);
      this.clientComptoir = '';
      this.charger();
      this.chargerEnCours();
    });
    this.horsLigne.demarrer();
    // Copies gardees sur l'appareil pour la caisse hors ligne, et son ecran charge d'avance.
    this.horsLigne.avecCopie('catalogue', this.pdv.catalogueCaisse()).subscribe({ next: (a) => this.articles.set(a) });
    this.horsLigne.avecCopie('categories', this.pdv.categories())
      .subscribe({ next: (c) => this.categories.set(c.filter((x) => x.actif)) });
    // Sans elles la commande se prend quand meme, avec une consigne ecrite.
    this.service.options().subscribe({ next: (g) => this.groupesOptions.set(g), error: () => undefined });
    this.horsLigne.avecCopie('societe', this.societeService.lire()).subscribe({ error: () => undefined });
    void import('../caisse/caisse').catch(() => undefined);
    // La cuisine fait avancer les lignes : la commande se relit regulierement.
    const minuterie = setInterval(() => {
      this.maintenant.set(Date.now());
      if (!this.occupe() && !this.paiement()) {
        this.charger();
        this.chargerEnCours();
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

  article(id: number): ArticlePdv | undefined {
    return this.parArticle().get(id);
  }

  /** Commandes qui attendent un geste : demande du client, plats prets a servir, addition a encaisser. */
  readonly urgentes = computed(() => this.enCours().filter((o) => this.rang(o) <= 2).length);

  /**
   * Commandes du panneau, filtrees puis regroupees par etat, de la plus
   * urgente a la plus calme ; dans un groupe, la plus ancienne d'abord.
   */
  readonly groupesCommandes = computed(() => {
    const motif = this.rechercheCommandes().trim().toLowerCase();
    const filtre = this.filtreCommandes();
    const retenues = this.enCours()
      .filter((o) => this.retenue(o, filtre))
      .filter((o) => !motif || o.repere.toLowerCase().includes(motif) || o.numero.toLowerCase().includes(motif)
        || o.serveurNom.toLowerCase().includes(motif))
      .sort((a, b) => this.rang(a) - this.rang(b) || a.ouverteLe.localeCompare(b.ouverteLe));
    const titres = ['A valider / appels', 'Prets a servir', 'Addition demandee', 'Articles a envoyer', 'En cuisine', 'Servies'];
    const classes = ['demande', 'pret', 'addition', 'attente', 'cuisine', 'servi'];
    return titres
      .map((titre, rang) => ({ titre, classe: classes[rang], commandes: retenues.filter((o) => this.rang(o) === rang) }))
      .filter((g) => g.commandes.length > 0);
  });

  ouvrirTiroir(): void {
    this.chargerEnCours();
    this.rechercheCommandes.set('');
    this.tiroir.set(true);
    setTimeout(() => this.champRechercheTiroir()?.nativeElement.focus());
  }

  /** Entree dans la recherche : on ouvre la premiere commande trouvee. */
  ouvrirPremiere(): void {
    const premiere = this.groupesCommandes()[0]?.commandes[0];
    if (premiere) {
      this.tiroir.set(false);
      void this.router.navigate(['/pdv/commandes', premiere.id]);
    }
  }

  compte(filtre: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'): number {
    return this.enCours().filter((o) => this.retenue(o, filtre)).length;
  }

  /** Ce qui se passe sur la commande, en quelques mots. */
  detailEtat(o: CommandeResume): string {
    if (o.appel === 'ADDITION') {
      return 'Le client demande l\'addition';
    }
    if (o.appel === 'SERVEUR') {
      return 'Le client appelle un serveur';
    }
    if (o.aValider > 0) {
      return o.enLigne ? `Commande en ligne : ${o.aValider} article(s) a valider`
        : `${o.aValider} article(s) a valider par la caisse`;
    }
    if (o.pretes > 0) {
      return `${o.pretes} article(s) pret(s) a servir`;
    }
    if (o.additionLe) {
      return 'Addition imprimee, en attente du reglement';
    }
    if (o.aEnvoyer > 0) {
      return `${o.aEnvoyer} article(s) pas encore envoye(s)`;
    }
    if (o.enPreparation > 0) {
      return `${o.enPreparation} article(s) en preparation`;
    }
    return o.total > 0 ? `reste ${Math.round(o.resteAPayer).toLocaleString('fr-FR')} F a regler` : 'aucun article';
  }

  private retenue(o: CommandeResume, filtre: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'): boolean {
    switch (filtre) {
      case 'urgentes':
        return this.rang(o) <= 2;
      case 'salle':
        return !!o.tableId;
      case 'comptoir':
        return !o.tableId && !o.enLigne;
      case 'en-ligne':
        return !!o.enLigne;
      default:
        return true;
    }
  }

  /** Rang d'urgence : 0 demande du client, 1 pret a servir, 2 addition, 3 a envoyer, 4 en cuisine, 5 servi. */
  private rang(o: CommandeResume): number {
    if (o.aValider > 0 || o.appel) {
      return 0;
    }
    if (o.pretes > 0) {
      return 1;
    }
    if (o.additionLe) {
      return 2;
    }
    if (o.aEnvoyer > 0) {
      return 3;
    }
    return o.enPreparation > 0 ? 4 : 5;
  }

  /** Etat d'une autre commande, en badge. */
  etatCommande(c: CommandeResume): { libelle: string; classe: string } {
    if (c.aValider > 0 || c.appel) {
      return { libelle: c.appel === 'ADDITION' ? 'Addition' : c.appel ? 'Appel' : 'Client', classe: 'demande' };
    }
    if (c.pretes > 0) {
      return { libelle: 'Pret', classe: 'pret' };
    }
    if (c.additionLe) {
      return { libelle: 'Addition', classe: 'addition' };
    }
    if (c.aEnvoyer > 0) {
      return { libelle: 'A envoyer', classe: 'attente' };
    }
    return c.enPreparation > 0 ? { libelle: 'En cuisine', classe: 'cuisine' } : { libelle: 'Servi', classe: 'servi' };
  }

  // ------------------------------------------------------------ saisie

  ajouter(article: ArticlePdv): void {
    if (this.salleFermee()) {
      this.erreur.set('Caisse fermee : un gerant doit ouvrir la session avant toute commande.');
      return;
    }
    if (this.optionsDe(article.id).length > 0) {
      this.composer({ articleId: article.id, libelle: article.nom });
      return;
    }
    this.poser(article.id);
  }

  private poser(articleId: number, note?: string, options?: OptionChoisie[]): void {
    const apres = () => {
      this.information.set(null);
      this.ligneNote.set(null);
    };
    if (this.id === 0) {
      this.ouvrirAuComptoir(articleId, note, options, apres);
      return;
    }
    this.executer(this.service.ajouter(this.id, articleId, 1, note, options), apres);
  }

  /** Premier article d'une vente au comptoir : la commande sans table nait avec lui. */
  private ouvrirAuComptoir(articleId: number, note: string | undefined, options: OptionChoisie[] | undefined, apres: () => void): void {
    if (this.occupe()) {
      return;
    }
    const heure = new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    const libelle = this.clientComptoir.trim() || `Comptoir ${heure}`;
    this.occupe.set(true);
    this.erreur.set(null);
    let ouverte = 0;
    this.service
      .ouvrir({ libelle, sessionId: this.session()?.id })
      .pipe(switchMap((c) => {
        ouverte = c.resume.id;
        return this.service.ajouter(ouverte, articleId, 1, note, options);
      }))
      .subscribe({
        next: (commande) => {
          this.occupe.set(false);
          apres();
          void this.router.navigate(['/pdv/commandes', commande.resume.id], { replaceUrl: true });
        },
        error: (e) => {
          this.occupe.set(false);
          const message = this.message(e, 'Ouverture de la vente impossible.');
          if (!ouverte) {
            this.erreur.set(message);
            return;
          }
          // La commande existe deja, l'article seul est refuse : on y reste, sinon chaque essai en ouvrirait une autre.
          void this.router.navigate(['/pdv/commandes', ouverte], { replaceUrl: true, state: { refus: message } });
        }
      });
  }

  /** Douchette sans Entree : le code complet dans la recherche passe a la commande. */
  private readonly finDeSaisie = new FinDeSaisie(() => this.ajouterSiCodeComplet());
  /** Lectures faites alors que le focus n'est pas dans la recherche. */
  private readonly douchette = new LecteurDouchette((code, parEntree) => {
    this.recherche.set(code);
    if (parEntree) {
      this.valider();
    } else {
      this.ajouterSiCodeComplet();
    }
  });

  captureDouchette(e: KeyboardEvent): void {
    const fenetreOuverte = this.tiroir() || this.paiement() || this.reglages() ||
      this.ligneNote() !== null || this.transfert() !== null;
    // Comme a la caisse boutique : F9 ouvre puis valide l'encaissement, F6/F7/F8 choisissent le moyen.
    const modeTouche = MODES_PAR_TOUCHE[e.key];
    if (this.dernierTicket() && (e.key === 'F9' || e.key === 'Escape')) {
      e.preventDefault();
      this.fermerTicket();
      return;
    }
    if (this.paiement() && (e.key === 'F9' || modeTouche)) {
      e.preventDefault();
      if (modeTouche) {
        this.choisirMode(modeTouche);
      } else {
        void this.encaisser();
      }
      return;
    }
    if (!fenetreOuverte && !this.dernierTicket() && (e.key === 'F9' || modeTouche)) {
      e.preventDefault();
      if (this.peutEncaisser && this.ouverte() && this.encaissable() && (this.commande()?.resume.resteAPayer ?? 0) > 0) {
        this.ouvrirPaiement(modeTouche ?? 'ESPECES');
      }
      return;
    }
    this.douchette.touche(e, !fenetreOuverte);
  }

  saisir(valeur: string): void {
    this.recherche.set(valeur);
    this.finDeSaisie.relancer();
  }

  /** Ajoute l'article dont le code-barres est exactement dans la recherche. */
  private ajouterSiCodeComplet(): boolean {
    const valeur = normaliserCodeBarres(this.recherche());
    const article = valeur.length >= 4 ? this.articles().find((a) => a.codeBarres === valeur) : undefined;
    if (!article) {
      return false;
    }
    this.ajouter(article);
    this.recherche.set('');
    return true;
  }

  /** Entree dans la recherche : un code-barres exact, ou le seul article filtre. */
  valider(): void {
    this.finDeSaisie.arreter();
    if (this.ajouterSiCodeComplet()) {
      return;
    }
    const filtres = this.articlesAffiches();
    if (filtres.length === 1) {
      this.ajouter(filtres[0]);
      this.recherche.set('');
    } else if (filtres.length === 0 && normaliserCodeBarres(this.recherche()).length >= 4) {
      this.erreur.set(`Aucun article pour « ${normaliserCodeBarres(this.recherche())} »`);
    }
  }

  changerQuantite(ligne: LigneCommande, quantite: number): void {
    if (!quantite || quantite <= 0) {
      this.retirer(ligne);
      return;
    }
    this.executer(this.service.modifierLigne(this.id, ligne.id, quantite, ligne.note));
  }

  retirer(ligne: LigneCommande): void {
    this.executer(this.service.retirerLigne(this.id, ligne.id));
  }

  ouvrirNote(ligne: LigneCommande): void {
    this.composer({ ligne, articleId: ligne.articleId, libelle: ligne.libelle });
  }

  private composer(plat: { ligne?: LigneCommande; articleId: number; libelle: string }): void {
    this.note = plat.ligne?.note ?? '';
    this.options.set(plat.ligne?.options ?? []);
    this.erreur.set(null);
    this.ligneNote.set(plat);
  }

  estChoisie(g: GroupeOptions, libelle: string): boolean {
    return this.options().some((o) => o.groupeId === g.id && o.libelle === libelle);
  }

  /** Un toucher choisit, un second retire ; dans une cuisson, le nouveau choix remplace l'ancien. */
  basculerOption(g: GroupeOptions, choix: { libelle: string; prix: number }): void {
    const retiree = this.estChoisie(g, choix.libelle);
    this.options.update((liste) => [
      ...liste.filter((o) => o.groupeId !== g.id || (!g.choixUnique && o.libelle !== choix.libelle)),
      ...(retiree ? [] : [{ groupeId: g.id, libelle: choix.libelle, prix: choix.prix }])
    ]);
  }

  /** Prix du plat avec les options choisies. */
  prixCompose(): number {
    const plat = this.ligneNote();
    const prixOptions = (liste: OptionChoisie[]) => liste.reduce((s, o) => s + o.prix, 0);
    const base = plat?.ligne
      ? plat.ligne.prixUnitaire - prixOptions(plat.ligne.options ?? [])
      : this.article(plat?.articleId ?? 0)?.prixVente ?? 0;
    return base + prixOptions(this.options());
  }

  ajouterConsigne(consigne: string): void {
    this.note = this.note ? `${this.note}, ${consigne}` : consigne;
  }

  enregistrerNote(): void {
    const plat = this.ligneNote();
    if (!plat) {
      return;
    }
    const note = this.note.trim() || undefined;
    const ligne = plat.ligne;
    if (!ligne) {
      this.poser(plat.articleId, note, this.options());
      return;
    }
    this.executer(this.service.modifierLigne(this.id, ligne.id, ligne.quantite, note, this.options()), () =>
      this.ligneNote.set(null)
    );
  }

  // ----------------------------------------------------------- service

  /** La caisse envoie en preparation ; le serveur transmet a la caisse. */
  async envoyer(): Promise<void> {
    const accepte = await this.operation.demander(this.peutEnvoyer
      ? { titre: 'Envoyer la commande en preparation ?', message: 'Les articles partent sur les ecrans de la cuisine et du bar.',
          libelleAction: 'Envoyer' }
      : { titre: 'Transmettre la commande a la caisse ?', message: 'La caisse la validera avant son envoi en preparation.',
          libelleAction: 'Transmettre' });
    if (!accepte) {
      return;
    }
    if (!this.peutEnvoyer) {
      this.executer(this.service.transmettre(this.id), () =>
        this.information.set('Commande transmise a la caisse : elle partira en preparation des sa validation.'));
      return;
    }
    this.executer(this.service.envoyer(this.id), () => this.information.set('Commande envoyee en preparation.'));
  }

  async validerDemandes(): Promise<void> {
    const accepte = await this.operation.demander({ titre: 'Valider la commande ?',
      message: 'Les articles demandes partent en preparation.', libelleAction: 'Valider' });
    if (!accepte) {
      return;
    }
    this.executer(this.service.validerDemandes(this.id), () =>
      this.information.set('Commande validee et envoyee en preparation.'));
  }

  refuserDemandes(): void {
    const serveur = this.transmisParServeur();
    this.executer(this.service.refuserDemandes(this.id), () => this.information.set(serveur
      ? 'Commande refusee : les articles du serveur reviennent a corriger.'
      : 'Commande du client refusee.'));
  }

  priseEnCompte(): void {
    this.executer(this.service.priseEnCompte(this.id));
  }

  servir(ligne?: LigneCommande): void {
    this.executer(this.service.servir(this.id, ligne ? [ligne.id] : undefined));
  }

  annulerLigne(ligne: LigneCommande): void {
    this.executer(this.service.annulerLigne(this.id, ligne.id));
  }

  imprimerAddition(): void {
    this.executer(this.service.addition(this.id), (commande) => {
      this.societeService.lire().subscribe({
        next: (societe) => imprimerAddition(commande, societe),
        error: () => imprimerAddition(commande, null)
      });
    });
  }

  ouvrirReglages(): void {
    this.couverts = this.commande()?.resume.couverts ?? null;
    this.erreur.set(null);
    this.reglages.set(true);
  }

  enregistrerCouverts(): void {
    this.executer(this.service.modifier(this.id, { couverts: this.couverts || null, note: this.commande()?.note }), () =>
      this.reglages.set(false)
    );
  }

  demanderTransfert(reunion = false): void {
    this.reunion.set(reunion);
    this.reglages.set(false);
    this.service.plan().subscribe({
      next: (plan) => this.transfert.set(plan.salles.flatMap((s) => s.tables).filter((t) => !t.commande)),
      error: (e) => this.erreur.set(this.message(e, 'Chargement des tables impossible.'))
    });
  }

  separer(tableId: number): void {
    this.executer(this.service.separerTable(this.id, tableId));
  }

  async transferer(t: TablePlan): Promise<void> {
    if (this.reunion()) {
      this.executer(this.service.reunirTable(this.id, t.table.id), () => {
        this.transfert.set(null);
        this.information.set(`Table ${t.table.nom} reunie : une seule commande et une seule addition.`);
      });
      return;
    }
    const accepte = await this.operation.demander({ titre: `Deplacer la commande sur la table ${t.table.nom} ?`,
      libelleAction: 'Deplacer' });
    if (!accepte) {
      return;
    }
    this.executer(this.service.transferer(this.id, t.table.id), () => {
      this.transfert.set(null);
      this.information.set(`Commande deplacee sur la table ${t.table.nom}.`);
    });
  }

  annulerCommande(): void {
    this.executer(this.service.annuler(this.id), (c) => {
      this.reglages.set(false);
      void this.router.navigateByUrl(c.resume.tableId ? '/pdv/salle' : '/pdv/comptoir');
    });
  }

  // ------------------------------------------------------ encaissement

  /** Des articles restent a envoyer : ils partent d'abord, puis la fenetre de paiement s'ouvre. */
  /** La commande se regle une fois preparee et entierement servie. */
  ouvrirPaiement(mode: ModePaiementPdv = 'ESPECES'): void {
    if (this.enAttente().length > 0) {
      this.erreur.set(this.peutEnvoyer
        ? "Envoyez d'abord les articles en preparation : ils devront etre servis avant l'encaissement."
        : "Transmettez d'abord les articles a la caisse : ils devront etre prepares et servis avant l'encaissement.");
      return;
    }
    if (this.proposees().length > 0) {
      this.erreur.set('Des articles attendent la validation de la caisse : ils devront etre prepares et servis avant l\'encaissement.');
      return;
    }
    if (this.nonServies().length > 0) {
      this.erreur.set(`${this.nonServies().length} article(s) pas encore servi(s) : la commande doit etre preparee et servie avant l'encaissement.`);
      return;
    }
    this.afficherPaiement(mode);
  }

  private afficherPaiement(mode: ModePaiementPdv): void {
    this.parConvive.set(false);
    this.parts.set({});
    this.remise.set(0);
    this.mode.set(mode === 'ESPECES' && this.chambre.reconnaitre(this.commande()?.resume.repere) ? 'CHAMBRE' : mode);
    this.reference = '';
    this.erreur.set(null);
    this.montantRecu.set(this.commande()?.resume.resteAPayer ?? 0);
    this.paiement.set(true);
    this.selectionnerRecu();
  }

  /** Touche affichee sur la tuile d'un moyen de paiement. */
  toucheDuMode(mode: ModePaiementPdv): string | null {
    return Object.keys(MODES_PAR_TOUCHE).find((t) => MODES_PAR_TOUCHE[t] === mode) ?? null;
  }

  choisirMode(mode: ModePaiementPdv): void {
    if (mode === 'CHAMBRE') {
      this.chambre.charger();
    }
    this.mode.set(mode);
    this.selectionnerRecu();
  }

  /** Le montant recu est pret a etre retape ; sur telephone, le clavier ne surgit pas tout seul. */
  private selectionnerRecu(): void {
    if (window.matchMedia('(min-width: 821px)').matches) {
      setTimeout(() => this.champRecu()?.nativeElement.select());
    }
  }

  basculerConvive(actif: boolean): void {
    this.parConvive.set(actif);
    this.parts.set({});
    this.montantRecu.set(this.montantAPayer());
  }

  changerPart(ligne: LigneCommande, delta: number): void {
    const actuelle = this.parts()[ligne.id] ?? 0;
    const suivante = Math.min(ligne.quantite, Math.max(0, actuelle + delta));
    this.parts.update((p) => ({ ...p, [ligne.id]: suivante }));
    this.montantRecu.set(this.montantAPayer());
  }

  async encaisser(): Promise<void> {
    if (this.occupe() || !this.paiementPossible()) {
      return;
    }
    const lignes = this.parConvive()
      ? Object.entries(this.parts())
          .filter(([, q]) => q > 0)
          .map(([ligneId, quantite]) => ({ ligneId: Number(ligneId), quantite }))
      : undefined;
    this.occupe.set(true);
    this.erreur.set(null);
    this.service
      .encaisser(this.id, {
        lignes,
        remise: this.remise() || 0,
        modePaiement: this.mode(),
        montantRecu: this.mode() === 'ESPECES' ? this.montantRecu() : null,
        referencePaiement: this.reference || undefined,
        sessionId: this.session()?.id,
        sejourId: this.mode() === 'CHAMBRE' ? this.chambre.sejourId() : null
      })
      .subscribe({
        next: (resultat) => {
          this.chambre.sejourId.set(null);
          this.occupe.set(false);
          this.paiement.set(false);
          this.commande.set(resultat.commande);
          this.dernierTicket.set(resultat.ticket);
          this.sessions.rafraichir();
          if (this.affichage.impressionAuto()) {
            this.imprimerTicket(resultat.ticket);
          }
          // Entree ferme l'ecran du paiement, comme « Client suivant » a la boutique.
          setTimeout(() => this.boutonContinuer()?.nativeElement.focus(), 50);
        },
        error: (e) => {
          this.occupe.set(false);
          this.erreur.set(this.message(e, 'Encaissement impossible.'));
        }
      });
  }

  imprimerTicket(ticket: Ticket): void {
    this.societeService.lire().subscribe({
      next: (societe) => imprimerTicket(ticket, societe),
      error: () => imprimerTicket(ticket, null)
    });
  }

  fermerTicket(): void {
    this.dernierTicket.set(null);
    if (!this.ouverte()) {
      // Vente au comptoir reglee : la caisse est prete pour le client suivant.
      void this.router.navigateByUrl(this.commande()?.resume.tableId ? '/pdv/salle' : '/pdv/comptoir');
    }
  }

  // ----------------------------------------------------------- interne

  /** Commande vide d'une vente au comptoir, avant le premier article. */
  private nouvelleVente(): CommandeDetail {
    return {
      resume: {
        id: 0, numero: '', repere: 'Vente au comptoir', serveurNom: this.auth.utilisateur()?.nomComplet ?? '',
        statut: 'OUVERTE', ouverteLe: new Date().toISOString(), total: 0, resteAPayer: 0,
        aEnvoyer: 0, enPreparation: 0, pretes: 0, aValider: 0
      },
      lignes: []
    };
  }

  private chargerEnCours(): void {
    this.service.plan().subscribe({
      next: (plan) => this.enCours.set([
        // Des tables reunies partagent une commande : elle ne figure qu'une fois.
        ...plan.salles.flatMap((s) => s.tables).filter((t) => t.commande?.tableId === t.table.id)
          .map((t) => t.commande).filter((c): c is CommandeResume => !!c?.id),
        ...plan.sansTable
      ]),
      error: () => undefined
    });
  }

  private charger(): void {
    if (this.id === 0) {
      return;
    }
    this.service.commande(this.id).subscribe({
      next: (commande) => {
        this.commande.set(commande);
        this.chargerBons(commande);
      },
      error: (e) => this.erreur.set(this.message(e, 'Commande introuvable.'))
    });
  }

  private executer(appel: ReturnType<RestaurationService['commande']>, ensuite?: (c: CommandeDetail) => void): void {
    this.occupe.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: (commande) => {
        this.occupe.set(false);
        this.commande.set(commande);
        this.chargerBons(commande);
        ensuite?.(commande);
      },
      error: (e) => {
        this.occupe.set(false);
        if (erreurReseau(e)) {
          this.horsLigne.signalerCoupure();
        }
        this.erreur.set(this.message(e, 'Operation impossible.'));
      }
    });
  }

  /** Nouvel exemplaire d'un bon (DUPLICATA), imprime tout de suite ici s'il passe par le navigateur. */
  reimprimerBon(bon: TravailImpression): void {
    this.impression.duplicata(bon.id).subscribe({
      next: (copie) => {
        if (copie.imprimanteMode === 'NAVIGATEUR') {
          this.impression.prendre([copie.id]).subscribe({ next: (pris) => imprimerBonsCuisine(pris.map((t) => t.bon)) });
        } else {
          this.information.set(`Duplicata envoye a ${copie.imprimanteNom}.`);
        }
        const c = this.commande();
        if (c) {
          this.bonsDe = null;
          this.chargerBons(c);
        }
      },
      error: (e) => this.erreur.set(this.message(e, 'Reimpression impossible.'))
    });
  }

  /** Relit les bons quand la commande change d'envois ou de lignes annulees. */
  private chargerBons(c: CommandeDetail): void {
    if (!this.peutEnvoyer || !c.resume.id) {
      this.bons.set([]);
      return;
    }
    const empreinte = c.resume.id + ':' + c.lignes.map((l) => l.id + l.statut).join(',');
    if (empreinte === this.bonsDe) {
      return;
    }
    this.bonsDe = empreinte;
    this.impression.deLaCommande(c.resume.id).subscribe({ next: (b) => this.bons.set(b), error: () => undefined });
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
