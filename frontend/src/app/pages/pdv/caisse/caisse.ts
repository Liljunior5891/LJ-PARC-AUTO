import { DatePipe, DecimalPipe } from '@angular/common';
import { ChoixSejour } from '../../../shared/choix-sejour';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { Component, ElementRef, OnDestroy, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';
import { CommandeEnLigne } from '../../../core/models/marketplace';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { AffichageCaisseService } from '../../../core/services/affichage-caisse.service';
import {
  ArticlePdv,
  CategoriePdv,
  ModePaiementPdv,
  Ticket,
  VenteResume
} from '../../../core/models/pdv';
import { Page } from '../../../core/models/models';
import { BonLivraison, ClientPdv, Conditionnement, Devis, DevisRequete, ReglagesMateriaux, RetourClient } from '../../../core/models/materiaux';
import { SaisieRetourPdv } from '../../../shared/saisie-retour-pdv';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { PdvService } from '../../../core/services/pdv.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { LieuxService } from '../../../core/services/lieux.service';
import { BonRetrait, DisponibiliteLieu, LieuCourt } from '../../../core/models/lieux';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { FinDeSaisie, LecteurDouchette, normaliserCodeBarres } from '../../../shared/code-barres';
import { BandeauSession } from '../../../shared/bandeau-session';
import { BoutonEspeces } from '../../../shared/bouton-especes';
import { BoutonRemise } from '../../../shared/tresorerie-pdv';
import { SocieteService } from '../../../core/services/societe.service';
import { Modale } from '../../../shared/modale';
import { imprimerTicket } from '../../../shared/ticket-pdv';
import { CompteClientPdv } from '../../../shared/compte-client-pdv';
import { OperationService } from '../../../core/operation/operation.service';
import { FormulaireClientPdv } from '../../../shared/formulaire-client-pdv';
import { PdvHorsLigneService, VenteHorsLigne } from '../../../core/services/pdv-hors-ligne.service';
import { erreurReseau } from '../../../core/services/agences-hors-ligne.service';
import { MESSAGE_ANNULATION } from '../../../core/operation/operation.interceptor';
import { imprimerBonsCuisine } from '../../../shared/bon-cuisine';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { OptionsPdvService } from '../../../core/services/options-pdv.service';
import { RemiseSaisie, montantRemise, remiseAuDelaDuPlafond, remiseExcessive, repartirRemise } from './remise-ligne';

/** Ligne du panier en cours de constitution. */
/** Part d'une ligne retiree dans un lieu : quantite de la ligne, et ce qui en est emporte tout de suite. */
interface PartLieu {
  lieuId: number;
  quantite: number | null;
  emporte: number | null;
}

/** Arrondi au millieme, pour comparer des quantites decimales. */
const arrondi = (n: number) => Math.round(n * 1000) / 1000;

interface LignePanier {
  article: ArticlePdv;
  /** Quincaillerie : conditionnement vendu (tonne, botte, carton) ; absent pour l'unite de base. */
  conditionnement?: Conditionnement | null;
  quantite: number;
  /** Remise sur ce seul produit, en francs sur toute la ligne ou en pourcentage. */
  remise?: RemiseSaisie;
}

/** Billets proposes en raccourci pour le montant recu en especes. */
const BILLETS = [500, 1000, 2000, 5000, 10000];

/** Cle d'une ligne : le produit et son conditionnement. */
const cle = (l: { article: ArticlePdv; conditionnement?: Conditionnement | null }) =>
  `${l.article.id}:${l.conditionnement?.id ?? 0}`;

/** Prix unitaire d'une ligne : celui du conditionnement, sinon celui du produit. */
const prix = (l: LignePanier) => l.conditionnement?.prixVente ?? l.article.prixVente;

/** Remise de la ligne en francs ; un pourcentage suit la quantite. */
const remiseDe = (l: LignePanier) => montantRemise(prix(l) * l.quantite, l.remise);

/** Unites de base sorties du stock par une ligne. */
const unitesDeBase = (l: LignePanier) => l.quantite * (l.conditionnement?.coefficient ?? 1);

/**
 * Caisse de la boutique, au meme format que celle du restaurant mais sans
 * table ni cuisine : les produits en photo a gauche, la commande du client a
 * droite, l'encaissement en une fenetre.
 * <p>
 * La recherche garde le focus pour la douchette (Entree valide le code lu).
 * Le panier reste dans le navigateur jusqu'a l'encaissement ; les prix
 * affiches viennent du catalogue, le serveur recalcule tout et fait foi.
 * <p>
 * En quincaillerie (type d'activite « materiaux »), la meme caisse choisit
 * le compte client, vend a credit ou avec acompte, propose les
 * conditionnements d'un produit (sac ou tonne), enregistre le panier en devis
 * et imprime la facture A4 ; chaque fonction suit les reglages de l'administrateur.
 */
/** Touches qui choisissent le moyen de paiement (et ouvrent l'encaissement depuis la caisse). */
const MODES_PAR_TOUCHE: Record<string, ModePaiementPdv> = { F6: 'ESPECES', F7: 'MOBILE_MONEY', F8: 'CARTE' };

/** « 3*ciment » ou « 3* » : quantite et reste de la recherche ; sans prefixe, quantite 1. */
export function decouperQuantite(valeur: string): { quantite: number; terme: string } {
  const m = /^\s*(\d+(?:[.,]\d+)?)\s*\*\s*(.*)$/.exec(valeur ?? '');
  if (!m) {
    return { quantite: 1, terme: valeur ?? '' };
  }
  const quantite = Number(m[1].replace(',', '.'));
  return { quantite: quantite > 0 ? quantite : 1, terme: m[2] };
}

@Component({
  selector: 'app-caisse',
  imports: [SaisieNombre, FormsModule, DecimalPipe, DatePipe, Modale, BandeauSession, BoutonEspeces, BoutonRemise, CompteClientPdv, FormulaireClientPdv, SuiteListe, SaisieRetourPdv, ChoixSejour],
  providers: [NoteDeChambreCaisse],
  templateUrl: './caisse.html',
  styleUrls: ['../commande/commande.scss', './caisse.scss'],
  host: { '(document:keydown)': 'captureDouchette($event)', '[class.sombre]': 'affichage.sombre()' }
})
export class Caisse implements OnInit, OnDestroy {
  private readonly service = inject(PdvService);
  private readonly auth = inject(AuthService);
  private readonly options = inject(OptionsPdvService);
  private readonly societeService = inject(SocieteService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly router = inject(Router);
  /** Vente sans connexion : copies du catalogue et file des ventes a envoyer. */
  readonly horsLigne = inject(PdvHorsLigneService);
  /** Restaurant passe sur cette caisse pendant une coupure : les bons de cuisine s'impriment ici. */
  readonly restauration = this.auth.estRestauration();

  readonly chambre = inject(NoteDeChambreCaisse);
  readonly modes = this.chambre.modes;
  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');
  readonly vendeur = this.auth.utilisateur()?.nomComplet ?? '';
  /** Theme sombre et menu replie, retenus sur ce poste. */
  readonly affichage = inject(AffichageCaisseService);
  /** Un poste de caisse a toujours la barre fine : le bouton « mode caisse » ne sert qu'aux autres. */
  readonly estPoste = this.auth.estPoste();

  /** Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune. */
  private readonly sessions = inject(SessionTravailService);
  readonly session = this.sessions.courante;
  readonly articles = signal<ArticlePdv[]>([]);
  readonly categories = signal<CategoriePdv[]>([]);
  readonly categorieChoisie = signal<number | null>(null);
  readonly recherche = signal('');
  readonly panier = signal<LignePanier[]>([]);
  readonly remise = signal(0);
  readonly erreur = signal<string | null>(null);
  readonly information = signal<string | null>(null);
  /** Sur telephone, une seule vue a la fois : les produits ou la commande. */
  readonly vueMobile = signal<'carte' | 'commande'>('carte');
  clientNom = '';

  // Encaissement
  readonly paiement = signal(false);
  readonly mode = signal<ModePaiementPdv>('ESPECES');
  readonly montantRecu = signal<number | null>(null);
  reference = '';
  readonly enCours = signal(false);
  readonly dernierTicket = signal<Ticket | null>(null);

  private readonly saisie = viewChild<ElementRef<HTMLInputElement>>('saisie');
  private readonly champRecu = viewChild<ElementRef<HTMLInputElement>>('champRecu');
  private readonly boutonClientSuivant = viewChild<ElementRef<HTMLButtonElement>>('clientSuivant');
  private readonly route = inject(ActivatedRoute);
  /** Confirmation des operations importantes (encaissement, commandes en ligne). */
  private readonly operation = inject(OperationService);

  // Commandes de la boutique en ligne : elles arrivent a la caisse, qui les accepte puis les encaisse.
  readonly marketplace = this.auth.aModule('MARKETPLACE');
  readonly commandesEnLigne = signal<CommandeEnLigne[]>([]);
  readonly fenetreEnLigne = signal(false);
  readonly nouvellesEnLigne = computed(() => this.commandesEnLigne().filter((c) => c.statut === 'NOUVELLE').length);
  /** Commande en ligne chargee dans le panier : le ticket la reglera et la clora. */
  readonly commandeEnLigne = signal<CommandeEnLigne | null>(null);
  motifRefus = '';
  readonly refusEnCours = signal<number | null>(null);
  private minuterie?: ReturnType<typeof setInterval>;

  // ------------------------------------------------ quincaillerie et materiaux
  readonly materiaux = this.auth.estMateriaux();
  readonly reglages = signal<ReglagesMateriaux | null>(null);
  /** Conditionnements vendables, par produit. */
  readonly conditionnements = signal<Map<number, Conditionnement[]>>(new Map());
  /** Produit dont on choisit l'unite de vente (sac, tonne...). */
  readonly choixUnite = signal<ArticlePdv | null>(null);
  /** Compte client de la vente. */
  readonly client = signal<ClientPdv | null>(null);
  readonly rechercheClient = signal('');
  readonly clientsTrouves = signal<ClientPdv[]>([]);
  /** Fiche client ouverte en creation depuis le comptoir. */
  readonly nouveauClient = signal(false);
  /** Compte client ouvert (versements). */
  readonly compteOuvert = signal<{ id: number; versement: boolean } | null>(null);
  private minuterieClient?: ReturnType<typeof setTimeout>;
  // Vente a credit
  readonly credit = signal(false);
  readonly acompte = signal<number | null>(0);
  /** Moyen « Compte client » choisi : l'argent depose par le client paie l'achat. */
  readonly parCompte = signal(false);
  // Retour / echange saisi depuis la caisse
  readonly fenetreRetour = signal(false);
  /** Retour en cours d'echange : son avoir paie le panier une fois valide. */
  readonly echange = signal<RetourClient | null>(null);
  // Livraison en plusieurs fois : ce que le client emporte maintenant, par ligne du panier.
  readonly resteALivrer = signal(false);
  readonly emportes = signal<Record<string, number | null>>({});
  /** Le caissier a confirme une vente qui entame le stock reserve ou depasse le stock (commerce general). */
  readonly stockConfirme = signal(false);
  /** Facture et recu sans le detail des remises (prix nets), choisi a la caisse et retenu sur l'appareil. */
  readonly remisesMasquees = signal(localStorage.getItem('pdv.remises-masquees') === '1');
  // Magasins et entrepots : chaque ligne se retire dans un lieu, le client part avec un bon.
  private readonly lieuxService = inject(LieuxService);
  readonly multiLieux = this.lieuxService.actif;
  readonly lieux = computed(() => this.lieuxService.etat()?.lieux ?? []);
  readonly magasin = signal<LieuCourt | null>(null);
  readonly disponibilites = signal<DisponibiliteLieu[]>([]);
  /** Repartition de chaque ligne entre les lieux (une part par lieu, au moins une). */
  readonly parts = signal<Record<string, PartLieu[]>>({});
  readonly bonsRetrait = signal<BonRetrait[]>([]);
  /** Le choix des lieux s'applique, sauf a une commande en ligne, remise en une fois au comptoir. */
  readonly choixLieux = computed(() => this.multiLieux() && !this.commandeEnLigne());
  // Devis
  readonly devisCharge = signal<Devis | null>(null);
  /** Le panier a change depuis le chargement du devis : il faut l'enregistrer avant de l'encaisser. */
  readonly devisModifie = signal(false);
  readonly fenetreDevis = signal(false);
  readonly devisOuverts = signal<Devis[]>([]);
  /** Fenetre des devis : recherche par numero, client ou telephone. */
  readonly rechercheDevis = signal('');
  readonly devisFiltres = computed(() => {
    const motif = this.rechercheDevis().trim().toLowerCase();
    return !motif ? this.devisOuverts() : this.devisOuverts().filter((d) =>
      [d.numero, d.clientNom, d.clientTelephone ?? ''].some((t) => t.toLowerCase().includes(motif)));
  });
  readonly totalDevis = computed(() => this.devisFiltres().reduce((s, d) => s + d.total, 0));

  initialesClient(nom: string): string {
    return (nom || '?').split(/\s+/).filter(Boolean).slice(0, 2).map((m) => m[0].toUpperCase()).join('');
  }
  readonly enregistrementDevis = signal(false);
  noteDevis = '';

  /** « 3* » tape avant le scan ou le produit : quantite ajoutee d'un coup (1 sinon). */
  readonly quantiteSaisie = computed(() => decouperQuantite(this.recherche()).quantite);
  /** Quantite tapee (« 3* ») en attente du choix de l'unite ; 1 le reste du temps. */
  private multiplicateur = 1;

  readonly articlesAffiches = computed(() => {
    const motif = normaliserCodeBarres(decouperQuantite(this.recherche()).terme).toLowerCase();
    const categorie = this.categorieChoisie();
    return this.articles().filter(
      (a) =>
        (categorie === null || a.categorieId === categorie) &&
        (!motif || a.nom.toLowerCase().includes(motif) || a.code.toLowerCase().includes(motif) ||
          (a.codeBarres ?? '').includes(motif))
    );
  });

  /** Nombre de produits par categorie, affiche sur les cartes de categorie. */
  readonly parCategorie = computed(() => {
    const nombres = new Map<number, number>();
    for (const a of this.articles()) {
      if (a.categorieId) {
        nombres.set(a.categorieId, (nombres.get(a.categorieId) ?? 0) + 1);
      }
    }
    return nombres;
  });

  /** Ligne du panier a l'unite de base, par produit : la carte du produit affiche alors son compteur. */
  readonly dansLePanier = computed(
    () => new Map(this.panier().filter((l) => !l.conditionnement).map((l) => [l.article.id, l]))
  );

  readonly totalBrut = computed(() => this.panier().reduce((somme, l) => somme + prix(l) * l.quantite - remiseDe(l), 0));
  readonly total = computed(() => Math.max(0, this.totalBrut() - (this.remise() || 0)));
  readonly nombreArticles = computed(() => this.panier().reduce((somme, l) => somme + l.quantite, 0));
  /** Du maintenant : le total, ou l'acompte d'une vente a credit. */
  readonly duMaintenant = computed(() => (this.credit() ? Math.min(this.acompte() ?? 0, this.total()) : this.total()));
  /** Argent depose par le client choisi, et pas encore utilise. */
  readonly soldeDepot = computed(() => this.client()?.soldeDepot ?? 0);
  /** Part prise sur le compte du client : tout ce qui est du, dans la limite de son solde. */
  readonly depotUtilise = computed(() =>
    this.parCompte() && this.soldeDepot() > 0 ? Math.min(this.soldeDepot(), this.duMaintenant()) : 0);
  /** Le compte du client paie tout : aucun autre moyen n'est demande. */
  readonly compteSuffit = computed(() => this.parCompte() && this.depotUtilise() > 0 && this.aPayer() === 0);
  /** Moyen envoye au serveur : « Compte client » s'il paie tout, sinon celui du reste. */
  readonly modeEnvoye = computed<ModePaiementPdv>(() => (this.compteSuffit() ? 'COMPTE_CLIENT' : this.mode()));
  /** Paye maintenant par le moyen choisi : ce qui est du, moins la part prise sur le depot. */
  readonly aPayer = computed(() => Math.max(0, this.duMaintenant() - this.depotUtilise()));

  /** Choisit ou quitte le moyen « Compte client ». */
  basculerCompte(): void {
    if (this.soldeDepot() <= 0) {
      return;
    }
    this.parCompte.update((v) => !v);
    this.montantRecu.set(this.aPayer());
  }
  readonly monnaie = computed(() => Math.max(0, (this.montantRecu() ?? 0) - this.aPayer()));
  /** Part de la somme due deja recue, pour la jauge de la fenetre d'encaissement. */
  readonly progression = computed(() =>
    this.aPayer() <= 0 ? 100 : Math.min(100, Math.round(((this.montantRecu() ?? 0) / this.aPayer()) * 100)));
  readonly billets = computed(() => {
    const total = this.aPayer();
    const suggestions = new Set<number>([total, Math.ceil(total / 1000) * 1000]);
    BILLETS.filter((b) => b > total).forEach((b) => suggestions.add(b));
    return [...suggestions].filter((v) => v >= total).sort((a, b) => a - b).slice(0, 5);
  });
  readonly paiementPossible = computed(() => {
    if (this.panier().length === 0) {
      return false;
    }
    if (this.credit() && (!this.client() || (this.acompte() ?? 0) < 0 || (this.acompte() ?? 0) >= this.total())) {
      return false;
    }
    if (this.choixLieux()) {
      if (!this.lignesLieuxValides()) {
        return false;
      }
    } else if (this.resteALivrer() && (!this.client() || !this.emportesValides())) {
      return false;
    }
    if (this.modeEnvoye() === 'CHAMBRE' && (!this.chambre.sejourId() || this.credit() || this.parCompte() || !!this.devisCharge())) {
      return false;
    }
    return this.mode() !== 'ESPECES' || (this.montantRecu() ?? 0) >= this.aPayer();
  });
  /** Livraison en plusieurs fois proposee a l'encaissement, si l'administrateur l'a activee. */
  readonly livraisonPossible = computed(() =>
    this.materiaux && !!this.reglages()?.livraisonDifferee && !this.commandeEnLigne()
      && this.panier().some((l) => l.article.suiviStock));
  /** Reglage de l'administrateur : on peut vendre au-dela du disponible, le surplus etant livre a l'arrivage. */
  readonly surArrivagePermis = computed(() =>
    this.livraisonPossible() && !!this.reglages()?.venteSurArrivage);
  /** Le panier depasse le disponible d'un produit : le client ne peut pas tout emporter. */
  readonly surVente = computed(() =>
    this.panier().some((l) => l.article.suiviStock && this.unitesPrises(l.article.id) > this.limiteEmporte(l.article)));

  /** Stock physique : le disponible plus ce qui est reserve pour d'autres clients. */
  physique(article: ArticlePdv): number {
    return arrondi(article.stockDisponible + (article.stockReserve ?? 0));
  }

  /**
   * Ce que le client peut emporter tout de suite : au commerce general, tout le stock
   * physique (le reserve d'autres clients peut etre entame, apres confirmation) ; sinon le disponible.
   */
  limiteEmporte(article: ArticlePdv): number {
    return this.materiaux ? Math.max(0, this.physique(article)) : article.stockDisponible;
  }

  /**
   * Commerce general : on peut depasser le disponible (le caissier confirmera a l'encaissement),
   * dans la limite du stock physique, ou au-dela si le reste peut etre livre plus tard.
   */
  depassementPermis(article: ArticlePdv, besoin: number): boolean {
    if (this.surArrivagePermis()) {
      return true;
    }
    return this.materiaux && (besoin <= this.physique(article) || !!this.reglages()?.livraisonDifferee);
  }

  /** Ce que le caissier doit confirmer avant d'encaisser : stock reserve entame, stock manquant. */
  readonly alertesStock = computed(() => {
    if (!this.materiaux) {
      return [] as string[];
    }
    const vus = new Set<number>();
    const alertes: string[] = [];
    for (const l of this.panier()) {
      const a = l.article;
      if (!a.suiviStock || vus.has(a.id)) {
        continue;
      }
      vus.add(a.id);
      const pris = this.unitesPrises(a.id);
      const dispo = a.stockDisponible;
      const reserve = a.stockReserve ?? 0;
      const physique = Math.max(0, this.physique(a));
      const u = a.unite ? ` ${a.unite}` : '';
      if (pris > physique) {
        alertes.push(`${a.nom} : ${physique === 0 ? 'stock a 0' : physique + u + ' en stock'}`
          + `${reserve > 0 ? ' (dont ' + reserve + ' reserve(s) pour d\'autres clients)' : ''}`
          + ` ; ${arrondi(pris - physique)}${u} manquant(s), a livrer au client a l'arrivage.`);
      } else if (pris > dispo) {
        alertes.push(`${a.nom} : vous prenez ${arrondi(pris - Math.max(0, dispo))}${u} sur les ${reserve}${u}`
          + ' reserve(s) pour d\'autres clients ; ils seront servis au prochain arrivage.');
      }
    }
    return alertes;
  });

  basculerRemisesMasquees(masquer: boolean): void {
    this.remisesMasquees.set(masquer);
    localStorage.setItem('pdv.remises-masquees', masquer ? '1' : '0');
  }
  /** Seuls les produits en stock se remettent ; un service compte comme livre. */
  readonly lignesARemettre = computed(() => this.panier().filter((l) => l.article.suiviStock));
  /** Chaque quantite est possible et il reste bien quelque chose a livrer. */
  readonly emportesValides = computed(() => {
    const lignes = this.lignesARemettre();
    const valeurs = lignes.map((l) => this.emporte(l));
    return lignes.every((l, i) => valeurs[i] >= 0 && valeurs[i] <= this.maximumEmporte(l))
      && lignes.some((l, i) => valeurs[i] < l.quantite);
  });
  /** Chaque lieu a la marchandise (sauf vente sur arrivage) et on n'emporte que depuis le magasin de la caisse. */
  readonly lignesLieuxValides = computed(() => this.problemeLieux() === null);

  /** Ce qui empeche d'encaisser avec la repartition actuelle, ou null. */
  readonly problemeLieux = computed<string | null>(() => {
    const lignes = this.lignesARemettre();
    const parLieu = new Map<string, number>();
    for (const l of lignes) {
      const parts = this.partsDe(l);
      if (parts.length === 0 || parts.some((p) => !p.lieuId)) {
        return `Choisissez le lieu de retrait de ${l.article.nom}.`;
      }
      if (new Set(parts.map((p) => p.lieuId)).size < parts.length) {
        return `${l.article.nom} : le meme lieu est choisi deux fois.`;
      }
      if (parts.some((_, i) => this.quantitePart(l, i) <= 0)) {
        return `${l.article.nom} : chaque lieu doit avoir une quantite.`;
      }
      const reste = this.resteARepartir(l);
      if (reste !== 0) {
        return `${l.article.nom} : ${reste > 0 ? 'il reste ' + reste + ' a repartir' : 'la repartition depasse la quantite vendue de ' + -reste}.`;
      }
      parts.forEach((p, i) => {
        const c = `${l.article.id}:${p.lieuId}`;
        parLieu.set(c, (parLieu.get(c) ?? 0) + this.quantitePart(l, i) * (l.conditionnement?.coefficient ?? 1));
      });
      if (parts.some((p, i) => (p.emporte ?? 0) < 0 || (p.emporte ?? 0) > this.maximumEmportePart(l, i))) {
        return `${l.article.nom} : la quantite emportee depasse ce qui est disponible au comptoir.`;
      }
    }
    if (!this.reglages()?.venteSurArrivage && !this.stockConfirme()) {
      for (const [c, besoin] of parLieu) {
        const [articleId, lieuId] = c.split(':').map(Number);
        if (arrondi(besoin) > this.dispoAuLieu(articleId, lieuId)) {
          const nom = lignes.find((l) => l.article.id === articleId)?.article.nom ?? '';
          const lieu = this.lieux().find((x) => x.id === lieuId)?.nom ?? '';
          return `${lieu} n'a pas assez de ${nom} (${this.dispoAuLieu(articleId, lieuId)} disponible).`;
        }
      }
    }
    return null;
  });
  /** Credit propose a l'encaissement : active par l'administrateur, et permis a ce profil. */
  readonly creditPossible = computed(() => {
    const r = this.reglages();
    return this.materiaux && !!r?.creditActif && (r.creditCaissier || this.estGestionnaire) && !this.commandeEnLigne();
  });

  /** Nombre entier de conditionnements que couvre le stock disponible. */
  disponiblesEn(stock: number, coefficient: number): number {
    return coefficient > 0 ? Math.floor(stock / coefficient) : 0;
  }

  /** Format des documents choisi par l'administrateur, affiche sur le bouton de la facture. */
  readonly formatDocuments = signal<'A4' | 'A5'>('A4');

  ngOnInit(): void {
    this.horsLigne.demarrer();
    this.chambre.charger(() => {
      this.clientNom = this.chambre.nomDemande(this.route.snapshot.queryParamMap.get('sejour')) ?? this.clientNom;
    });
    this.horsLigne.avecCopie('societe', this.societeService.lire())
      .subscribe({ next: (s) => this.formatDocuments.set(s.formatDocuments ?? 'A4') });
    // Catalogue et categories gardes sur l'appareil : la caisse vend encore sans connexion.
    this.horsLigne.avecCopie('catalogue', this.service.catalogueCaisse()).subscribe({ next: (a) => this.articles.set(a) });
    this.horsLigne.avecCopie('categories', this.service.categories())
      .subscribe({ next: (c) => this.categories.set(c.filter((x) => x.actif)) });
    this.refocaliser();
    if (this.marketplace) {
      this.chargerEnLigne();
      this.minuterie = setInterval(() => this.chargerEnLigne(), 30_000);
      // Ouverte depuis la notification d'une nouvelle commande en ligne.
      if (this.route.snapshot.queryParamMap.has('enLigne')) {
        this.fenetreEnLigne.set(true);
      }
    }
    if (this.materiaux) {
      this.initialiserMateriaux();
    }
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
    clearTimeout(this.minuterieClient);
    this.finDeSaisie.arreter();
    this.douchette.arreter();
    this.douchetteRemise.arreter();
  }

  // ---------------------------------------------------- commandes en ligne

  chargerEnLigne(): void {
    this.service.commandesEnLigne().subscribe({
      next: (commandes) => this.commandesEnLigne.set(commandes),
      error: () => this.commandesEnLigne.set([])
    });
  }

  async avancerEnLigne(commande: CommandeEnLigne, statut: 'CONFIRMEE' | 'PRETE' | 'EN_LIVRAISON' | 'ANNULEE'): Promise<void> {
    const libelles = {
      CONFIRMEE: { titre: 'Accepter', action: 'Accepter' },
      PRETE: { titre: 'Marquer prete', action: 'Marquer prete' },
      EN_LIVRAISON: { titre: 'Mettre en livraison', action: 'Mettre en livraison' },
      ANNULEE: { titre: 'Refuser', action: 'Refuser' }
    }[statut];
    const accepte = await this.operation.demander({
      titre: `${libelles.titre} la commande ${commande.numero} ?`,
      message: statut === 'ANNULEE' ? 'Le client verra le refus sur son lien de suivi.' : undefined,
      libelleAction: libelles.action,
      danger: statut === 'ANNULEE'
    });
    if (!accepte) {
      return;
    }
    this.erreur.set(null);
    this.service.changerStatutEnLigne(commande.id, statut, statut === 'ANNULEE' ? this.motifRefus.trim() || undefined : undefined)
      .subscribe({
        next: () => {
          this.refusEnCours.set(null);
          this.motifRefus = '';
          this.chargerEnLigne();
        },
        error: (e) => this.erreur.set(this.message(e, 'Operation impossible.'))
      });
  }

  /** Remise au client : la commande en ligne passe dans le panier, puis s'encaisse comme une vente. */
  encaisserEnLigne(commande: CommandeEnLigne): void {
    const lignes: LignePanier[] = [];
    for (const l of commande.lignes) {
      const article = this.articles().find((a) => a.id === l.articleId);
      if (!article) {
        this.erreur.set(`${l.libelle} n'est plus au catalogue de la caisse : encaissez cette commande a la main.`);
        return;
      }
      lignes.push({ article, quantite: l.quantite });
    }
    this.panier.set(lignes);
    this.remise.set(0);
    this.clientNom = commande.clientNom;
    this.commandeEnLigne.set(commande);
    this.fenetreEnLigne.set(false);
    this.vueMobile.set('commande');
    // Deja payee en ligne : le reglement est du mobile money, reference de la commande.
    this.ouvrirPaiement(commande.statutPaiement === 'PAYEE' ? 'MOBILE_MONEY' : 'ESPECES');
    if (commande.statutPaiement === 'PAYEE') {
      this.reference = commande.numero;
    }
  }

  // -------------------------------------------------------------- panier

  /** Douchette sans Entree : le code complet dans la recherche passe au panier. */
  private readonly finDeSaisie = new FinDeSaisie(() => this.ajouterSiCodeComplet());
  /** Lectures faites alors que le focus n'est pas dans la recherche. */
  private readonly douchette = new LecteurDouchette((code, parEntree) => {
    // « 3* » deja tape : la lecture le complete au lieu de l'effacer.
    const prefixe = /^\s*\d+(?:[.,]\d+)?\s*\*\s*$/.test(this.recherche()) ? this.recherche().trim() : '';
    this.recherche.set(prefixe + code);
    if (parEntree) {
      this.valider();
    } else if (!this.ajouterSiCodeComplet()) {
      this.refocaliser();
    }
  });

  /**
   * Saisie dans la recherche. Beaucoup de douchettes n'envoient pas Entree
   * apres le code : des que la frappe s'arrete et que le champ contient
   * exactement le code-barres d'un produit, celui-ci passe au panier.
   */
  saisir(valeur: string): void {
    this.recherche.set(valeur);
    this.finDeSaisie.relancer();
  }

  /** Ajoute le produit (ou le conditionnement) dont le code-barres est exactement dans la recherche. */
  private ajouterSiCodeComplet(): boolean {
    const { quantite, terme } = decouperQuantite(this.recherche());
    const valeur = normaliserCodeBarres(terme);
    if (valeur.length < 4) {
      return false;
    }
    if (this.ajouterConditionnementParCode(valeur, quantite)) {
      return true;
    }
    const article = this.articles().find((a) => a.codeBarres === valeur);
    if (!article) {
      return false;
    }
    this.ajouter(article, quantite);
    this.recherche.set('');
    return true;
  }

  /** Entree dans la recherche : un code lu a la douchette, ou le seul produit filtre. */
  valider(): void {
    this.finDeSaisie.arreter();
    const { quantite, terme } = decouperQuantite(this.recherche());
    const valeur = normaliserCodeBarres(terme);
    if (!valeur) {
      return;
    }
    if (this.ajouterConditionnementParCode(valeur, quantite)) {
      return;
    }
    const exact = this.articles().find(
      (a) => a.codeBarres === valeur || a.code.toLowerCase() === valeur.toLowerCase()
    );
    if (exact) {
      this.ajouter(exact, quantite);
      this.recherche.set('');
      return;
    }
    const filtres = this.articlesAffiches();
    if (filtres.length === 1) {
      this.ajouter(filtres[0], quantite);
      this.recherche.set('');
      return;
    }
    // Code absent du catalogue charge (produit cree depuis) : le serveur tranche.
    this.service.articleParCode(valeur).subscribe({
      next: (article) => {
        this.articles.update((liste) => [...liste, article]);
        this.ajouter(article, quantite);
        this.recherche.set('');
      },
      error: () => this.signaler(`Aucun produit pour « ${valeur} »`)
    });
  }

  /**
   * Produit touche ou lu. En quincaillerie, un produit vendu sous plusieurs
   * unites (sac, tonne) fait d'abord choisir l'unite.
   */
  ajouter(article: ArticlePdv, quantite = 1): void {
    // Produit touche apres avoir tape « 3* » : la quantite s'applique et la recherche se vide.
    const saisie = decouperQuantite(this.recherche());
    if (quantite === 1 && saisie.quantite > 1 && !saisie.terme) {
      quantite = saisie.quantite;
      this.recherche.set('');
    }
    this.fermerVenteTerminee();
    if ((this.conditionnements().get(article.id)?.length ?? 0) > 0) {
      // La quantite attend le choix de l'unite ; fermer la fenetre l'abandonne.
      this.multiplicateur = quantite;
      this.choixUnite.set(article);
      return;
    }
    this.ajouterLigne(article, null, quantite);
  }

  /** Ajoute une unite (ou un conditionnement) au panier, si le stock le permet. */
  ajouterLigne(article: ArticlePdv, conditionnement: Conditionnement | null, quantite?: number): void {
    this.choixUnite.set(null);
    this.fermerVenteTerminee();
    // Sans quantite donnee : celle tapee avant le choix de l'unite (1 sinon).
    const nombre = quantite ?? this.multiplicateur;
    this.multiplicateur = 1;
    const besoin = (conditionnement?.coefficient ?? 1) * nombre + this.unitesPrises(article.id);
    if (article.suiviStock && besoin > article.stockDisponible && !this.depassementPermis(article, besoin)) {
      this.signaler(`Stock insuffisant pour ${article.nom}${conditionnement ? ' (' + conditionnement.nom + ')' : ''}`);
      return;
    }
    if (article.suiviStock && this.materiaux && besoin > article.stockDisponible) {
      this.avertirStock(article, besoin);
    }
    const nouvelle: LignePanier = { article, conditionnement, quantite: nombre };
    this.panier.update((lignes) => {
      const existante = lignes.find((l) => cle(l) === cle(nouvelle));
      return existante
        ? lignes.map((l) => (l === existante ? { ...l, quantite: l.quantite + nombre } : l))
        : [...lignes, nouvelle];
    });
    this.devisModifie.set(true);
    this.information.set(null);
    this.refocaliser();
  }

  /** Choix de l'unite abandonne : la quantite tapee ne reste pas en attente. */
  fermerChoixUnite(): void {
    this.choixUnite.set(null);
    this.multiplicateur = 1;
  }

  changerQuantite(ligne: LignePanier, quantite: number): void {
    if (!quantite || quantite <= 0) {
      this.retirer(ligne);
      return;
    }
    const coefficientLigne = ligne.conditionnement?.coefficient ?? 1;
    const besoinLigne = this.unitesPrises(ligne.article.id) - unitesDeBase(ligne) + quantite * coefficientLigne;
    if (ligne.article.suiviStock && this.materiaux && besoinLigne > ligne.article.stockDisponible
        && this.depassementPermis(ligne.article, besoinLigne)) {
      this.avertirStock(ligne.article, besoinLigne);
    } else if (ligne.article.suiviStock && !this.surArrivagePermis()) {
      const coefficient = ligne.conditionnement?.coefficient ?? 1;
      const autres = this.unitesPrises(ligne.article.id) - unitesDeBase(ligne);
      const plafond = this.materiaux ? this.physique(ligne.article) : ligne.article.stockDisponible;
      const maximum = Math.floor(((plafond - autres) / coefficient) * 1000) / 1000;
      if (quantite > maximum) {
        this.signaler(`Seulement ${ligne.article.stockDisponible} ${ligne.article.unite ?? ''} de ${ligne.article.nom} disponible(s)`);
        quantite = Math.max(0, maximum);
        if (quantite <= 0) {
          this.retirer(ligne);
          return;
        }
      }
    }
    this.panier.update((lignes) => lignes.map((l) => (cle(l) === cle(ligne) ? { ...l, quantite } : l)));
    this.devisModifie.set(true);
  }

  /** Message a la caisse des qu'un produit depasse son disponible ; la vente se confirme a l'encaissement. */
  private avertirStock(article: ArticlePdv, besoin: number): void {
    const physique = Math.max(0, this.physique(article));
    this.information.set(besoin > physique
      ? `Attention : ${article.nom} n'a que ${physique} en stock. Le reste sera livre au client a l'arrivage (confirmation a l'encaissement).`
      : `Attention : vous touchez au stock reserve de ${article.nom} (${article.stockReserve ?? 0} reserve(s) pour d'autres clients). Confirmation a l'encaissement.`);
  }

  retirer(ligne: LignePanier): void {
    this.panier.update((lignes) => lignes.filter((l) => cle(l) !== cle(ligne)));
    this.devisModifie.set(true);
    this.refocaliser();
  }

  viderPanier(): void {
    this.commandeEnLigne.set(null);
    this.panier.set([]);
    this.remise.set(0);
    this.clientNom = '';
    this.client.set(null);
    this.devisCharge.set(null);
    this.devisModifie.set(false);
    this.noteDevis = '';
    this.refocaliser();
  }

  /** Ligne dont la remise est en cours de saisie. */
  readonly remiseOuverte = signal<string | null>(null);

  basculerRemiseLigne(l: LignePanier): void {
    this.remiseOuverte.update((ouverte) => (ouverte === this.cleLigne(l) ? null : this.cleLigne(l)));
    // Le champ s'ouvre sous la ligne, parfois hors de vue en bas du panier.
    setTimeout(() => {
      const champ = document.querySelector<HTMLInputElement>('.saisie-remise input');
      champ?.scrollIntoView({ block: 'nearest' });
      champ?.focus();
    });
  }

  /** Remise telle qu'elle etait avant la rafale de touches en cours, pour la retablir si c'etait une lecture. */
  private avantRafale: { cle: string; remise?: RemiseSaisie } | null = null;
  private derniereToucheRemise = 0;
  /** Article scanne alors que le curseur est reste dans la remise : le code va a la recherche, pas dans le montant. */
  private readonly douchetteRemise = new LecteurDouchette((code, parEntree) => {
    const avant = this.avantRafale;
    this.panier.update((lignes) => lignes.map((l) => (this.cleLigne(l) === avant?.cle ? { ...l, remise: avant.remise } : l)));
    this.remiseOuverte.set(null);
    this.recherche.set(code);
    if (parEntree) {
      this.valider();
    } else if (!this.ajouterSiCodeComplet()) {
      this.refocaliser();
    }
  }, 8, true);

  toucheRemise(e: KeyboardEvent, l: LignePanier): void {
    const maintenant = Date.now();
    if (maintenant - this.derniereToucheRemise > 100) {
      this.avantRafale = { cle: this.cleLigne(l), remise: l.remise };
    }
    this.derniereToucheRemise = maintenant;
    this.douchetteRemise.touche(e);
    if (e.key === 'Enter' && !e.defaultPrevented) {
      this.remiseOuverte.set(null);
      this.refocaliser();
    }
  }

  changerRemiseLigne(ligne: LignePanier, valeur: number | null, pourcent: boolean): void {
    const remise = valeur && valeur > 0 ? { valeur, pourcent } : { valeur: 0, pourcent };
    this.panier.update((lignes) => lignes.map((l) => (l === ligne ? { ...l, remise } : l)));
    this.devisModifie.set(true);
  }

  /** Francs ou pourcentage : le nombre deja tape ne change pas de sens, il est a ressaisir. */
  changerUniteRemise(ligne: LignePanier, pourcent: boolean): void {
    if (!!ligne.remise?.pourcent !== pourcent) {
      this.changerRemiseLigne(ligne, null, pourcent);
    }
  }

  remiseRefusee(l: LignePanier): boolean {
    return remiseExcessive(prix(l) * l.quantite, l.remise);
  }

  remiseLigne(l: LignePanier): number {
    return remiseDe(l);
  }

  prixLigne(l: LignePanier): number {
    return prix(l);
  }

  libelleUnite(l: LignePanier): string {
    return l.conditionnement?.nom ?? l.article.unite ?? 'unite';
  }

  // -------------------------------------------------------- encaissement

  async ouvrirPaiement(mode: ModePaiementPdv = 'ESPECES'): Promise<void> {
    if (this.panier().length === 0) {
      return;
    }
    const refusee = this.panier().find((l) => this.remiseRefusee(l));
    if (refusee) {
      this.signaler(`La remise sur ${refusee.article.nom} depasse son prix : corrigez-la avant d'encaisser.`);
      return;
    }
    this.stockConfirme.set(false);
    const alertes = this.alertesStock();
    if (alertes.length) {
      const accepte = await this.operation.demander({
        titre: 'Stock reserve ou insuffisant',
        message: alertes.join(' — ') + ' Continuer la vente ?',
        libelleAction: 'Oui, continuer la vente',
        danger: true
      });
      if (!accepte) {
        return;
      }
      this.stockConfirme.set(true);
    }
    if (!this.horsLigne.enLigne()) {
      // Sans connexion, seules les especes peuvent etre gardees sur l'appareil.
      mode = 'ESPECES';
    }
    if (!this.session()) {
      // Pas de vente sans session : seul un gerant l'ouvre.
      this.signaler(this.sessions.choixRequis()
        ? 'Choisissez d\'abord la caisse sur laquelle vous encaissez.'
        : 'Caisse fermee : un gerant doit ouvrir la session avant toute vente.');
      return;
    }
    if (this.materiaux && this.reglages()?.clientObligatoire && !this.client()) {
      this.signaler('Choisissez d\'abord le client : chaque vente doit etre rattachee a une fiche client.');
      return;
    }
    this.mode.set(mode === 'ESPECES' && this.horsLigne.enLigne() && this.chambre.reconnaitre(this.clientNom) ? 'CHAMBRE' : mode);
    this.credit.set(false);
    this.parCompte.set(false);
    this.acompte.set(0);
    this.resteALivrer.set(false);
    this.emportes.set({});
    if (this.choixLieux()) {
      this.preparerLieux();
    } else if (this.surVente()) {
      if (!this.client()) {
        this.signaler('Le panier depasse le stock disponible : choisissez la fiche du client, le surplus lui sera livre a l\'arrivage.');
        return;
      }
      this.basculerLivraison(true);
    }
    this.montantRecu.set(this.total());
    if (this.avoirAppliquable()) {
      // Echange : l'avoir du retour paie d'abord le panier.
      this.parCompte.set(true);
      this.montantRecu.set(this.aPayer());
    }
    this.reference = '';
    this.erreur.set(null);
    this.paiement.set(true);
    this.selectionnerRecu();
  }

  cleLigne(l: LignePanier): string {
    return this.clePart(l);
  }

  /**
   * Cle propre a une ligne du panier : un devis peut contenir deux fois le meme produit
   * (a deux prix), et chaque ligne a alors sa propre repartition entre les lieux.
   */
  clePart(l: LignePanier): string {
    const memes = this.panier().filter((x) => cle(x) === cle(l));
    const rang = memes.indexOf(l);
    return rang > 0 ? `${cle(l)}#${rang}` : cle(l);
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

  /** Lit le magasin de la caisse et les stocks, puis propose un lieu pour chaque ligne. */
  private preparerLieux(): void {
    const session = this.session();
    this.bonsRetrait.set([]);
    this.resteALivrer.set(true);
    const articles = [...new Set(this.lignesARemettre().map((l) => l.article.id))];
    if (!session || articles.length === 0) {
      return;
    }
    this.lieuxService.lieuDeCaisse(session.caisseId).subscribe({
      next: (magasin) => {
        this.magasin.set(magasin);
        this.lieuxService.disponibilites(articles).subscribe({
          next: (d) => {
            this.disponibilites.set(d);
            const parts: Record<string, PartLieu[]> = {};
            for (const l of this.lignesARemettre()) {
              parts[this.clePart(l)] = this.proposerParts(l, magasin.id);
            }
            this.parts.set(parts);
          },
          error: () => this.erreur.set('Lecture du stock des lieux impossible.')
        });
      },
      error: () => this.erreur.set('Lecture du magasin de la caisse impossible.')
    });
  }

  /**
   * Au comptoir s'il a tout, sinon le premier lieu qui a tout ; si aucun lieu n'a tout,
   * la ligne se repartit d'elle-meme : le comptoir d'abord, puis les autres lieux.
   */
  private proposerParts(l: LignePanier, magasinId: number): PartLieu[] {
    const coef = l.conditionnement?.coefficient ?? 1;
    const enUnite = (n: number) => Math.floor((Math.max(0, n) / coef) * 1000) / 1000;
    const dispo = (lieuId: number) => enUnite(this.dispoAuLieu(l.article.id, lieuId));
    if (dispo(magasinId) >= l.quantite) {
      return [{ lieuId: magasinId, quantite: l.quantite, emporte: l.quantite }];
    }
    const ordre = [magasinId, ...this.lieux().map((x) => x.id).filter((id) => id !== magasinId)];
    const entier = ordre.find((id) => dispo(id) >= l.quantite);
    if (entier !== undefined) {
      return [{ lieuId: entier, quantite: l.quantite, emporte: 0 }];
    }
    const parts: PartLieu[] = [];
    let reste = l.quantite;
    const prendre = (id: number, quantite: number) => {
      const pris = Math.min(reste, quantite);
      if (pris <= 0) {
        return;
      }
      const part = parts.find((x) => x.lieuId === id);
      if (part) {
        part.quantite = arrondi((part.quantite ?? 0) + pris);
        part.emporte = id === magasinId ? part.quantite : 0;
      } else {
        parts.push({ lieuId: id, quantite: arrondi(pris), emporte: id === magasinId ? arrondi(pris) : 0 });
      }
      reste = arrondi(reste - pris);
    };
    // D'abord le stock libre de chaque lieu...
    for (const id of ordre) {
      prendre(id, dispo(id));
    }
    // ... puis, la vente etant confirmee, ce qui est reserve pour d'autres clients.
    if (reste > 0 && this.stockConfirme()) {
      for (const id of ordre) {
        prendre(id, enUnite(this.stockAuLieu(l.article.id, id) - Math.max(0, this.dispoAuLieu(l.article.id, id))));
      }
    }
    // Pas assez nulle part (vente sur arrivage) : le reste attend au premier lieu.
    if (reste > 0) {
      if (parts.length) {
        parts[0].quantite = arrondi((parts[0].quantite ?? 0) + reste);
      } else {
        parts.push({ lieuId: magasinId, quantite: l.quantite, emporte: 0 });
      }
    }
    return parts;
  }


  partsDe(l: LignePanier): PartLieu[] {
    return this.parts()[this.clePart(l)] ?? [];
  }

  /** Lieu de la premiere part : celui de toute la ligne quand elle n'est pas repartie. */
  lieuLigne(l: LignePanier): number {
    return this.partsDe(l)[0]?.lieuId;
  }

  /** Quantite d'une part ; une seule part couvre toute la ligne. */
  quantitePart(l: LignePanier, index: number): number {
    const parts = this.partsDe(l);
    return parts.length === 1 ? l.quantite : parts[index]?.quantite ?? 0;
  }

  /** Quantite encore a placer dans un lieu (negative si la repartition depasse). */
  resteARepartir(l: LignePanier): number {
    const parts = this.partsDe(l);
    return arrondi(l.quantite - parts.reduce((s, _, i) => s + this.quantitePart(l, i), 0));
  }

  /** Total emporte tout de suite pour la ligne, toutes parts confondues. */
  emporteLieux(l: LignePanier): number {
    return arrondi(this.partsDe(l).reduce((s, p) => s + (p.emporte ?? 0), 0));
  }

  private modifierParts(l: LignePanier, maj: (parts: PartLieu[]) => PartLieu[]): void {
    this.parts.update((v) => ({ ...v, [this.clePart(l)]: maj((v[this.clePart(l)] ?? []).map((p) => ({ ...p }))) }));
  }

  changerLieuPart(l: LignePanier, index: number, lieuId: number): void {
    this.modifierParts(l, (parts) => {
      parts[index].lieuId = lieuId;
      parts[index].emporte = lieuId === this.magasin()?.id ? this.maximumEmportePartAu(l, lieuId, this.quantitePart(l, index)) : 0;
      return parts;
    });
  }

  changerQuantitePart(l: LignePanier, index: number, quantite: number | null): void {
    this.modifierParts(l, (parts) => {
      parts[index].quantite = quantite;
      const max = this.maximumEmportePartAu(l, parts[index].lieuId, quantite ?? 0);
      if ((parts[index].emporte ?? 0) > max) {
        parts[index].emporte = max;
      }
      return parts;
    });
  }

  changerEmportePart(l: LignePanier, index: number, valeur: number | null): void {
    this.modifierParts(l, (parts) => {
      parts[index].emporte = valeur;
      return parts;
    });
  }

  /** Ajoute un lieu a la ligne, avec ce qui reste a repartir, dans un lieu qui a encore du stock. */
  ajouterPart(l: LignePanier): void {
    this.modifierParts(l, (parts) => {
      if (parts.length === 1) {
        parts[0].quantite = l.quantite;
      }
      const pris = new Set(parts.map((p) => p.lieuId));
      const libres = this.lieux().filter((x) => !pris.has(x.id));
      const lieu = libres.find((x) => this.dispoAuLieu(l.article.id, x.id) > 0) ?? libres[0];
      if (!lieu) {
        return parts;
      }
      const reste = Math.max(0, arrondi(l.quantite - parts.reduce((s, p) => s + (p.quantite ?? 0), 0)));
      parts.push({ lieuId: lieu.id, quantite: reste || null, emporte: 0 });
      return parts;
    });
  }

  retirerPart(l: LignePanier, index: number): void {
    this.modifierParts(l, (parts) => {
      parts.splice(index, 1);
      if (parts.length === 1) {
        parts[0].quantite = l.quantite;
      }
      return parts;
    });
  }

  /** Un lieu de plus est possible : il en reste un qui n'est pas deja choisi pour la ligne. */
  peutAjouterPart(l: LignePanier): boolean {
    return this.partsDe(l).length < this.lieux().length;
  }

  maximumEmportePart(l: LignePanier, index: number): number {
    const part = this.partsDe(l)[index];
    return part ? this.maximumEmportePartAu(l, part.lieuId, this.quantitePart(l, index)) : 0;
  }

  /** On n'emporte que ce qui est au magasin de la caisse ; ailleurs, tout part avec le bon de retrait. */
  private maximumEmportePartAu(l: LignePanier, lieuId: number, quantite: number): number {
    if (lieuId !== this.magasin()?.id) {
      return 0;
    }
    const dispo = this.stockConfirme() ? this.stockAuLieu(l.article.id, lieuId) : this.dispoAuLieu(l.article.id, lieuId);
    const disponible = dispo / (l.conditionnement?.coefficient ?? 1);
    return Math.max(0, Math.min(quantite, disponible));
  }

  /** Lignes envoyees au serveur : une par part, chacune avec son lieu et ce qui est emporte. */
  private lignesParLieu(l: LignePanier): { quantite: number; quantiteLivree: number | null; lieuId: number | null }[] {
    if (!(this.choixLieux() && l.article.suiviStock)) {
      return [{ quantite: l.quantite, quantiteLivree: this.resteALivrer() && l.article.suiviStock ? this.emporte(l) : null, lieuId: null }];
    }
    return this.partsDe(l).map((p, i) => ({ quantite: this.quantitePart(l, i), quantiteLivree: p.emporte ?? 0, lieuId: p.lieuId }));
  }

  /** Stock physique du lieu (reserve compris) : ce qu'on peut emporter apres confirmation. */
  stockAuLieu(articleId: number, lieuId: number): number {
    return Math.max(0, this.disponibilites().find((d) => d.articleId === articleId && d.lieuId === lieuId)?.stock ?? 0);
  }

  dispoAuLieu(articleId: number, lieuId: number): number {
    return this.disponibilites().find((d) => d.articleId === articleId && d.lieuId === lieuId)?.disponible ?? 0;
  }

  /** Produits du panier qui se retirent dans un lieu (ceux dont le stock est suivi). */
  readonly lignesAvecLieu = computed(() => this.panier().filter((l) => l.article.suiviStock));

  /** Lieu commun a toutes les lignes, ou null quand elles se retirent dans des lieux differents. */
  readonly lieuCommun = computed(() => {
    const lignes = this.lignesAvecLieu();
    if (lignes.some((l) => this.partsDe(l).length !== 1)) {
      return null;
    }
    const ids = new Set(lignes.map((l) => this.lieuLigne(l)));
    return ids.size === 1 ? [...ids][0] ?? null : null;
  });

  /** Nombre de produits que le lieu peut servir en entier, pour guider le choix global. */
  produitsServis(lieuId: number): number {
    return this.lignesAvecLieu().filter((l) => this.dispoAuLieu(l.article.id, lieuId) >= unitesDeBase(l)).length;
  }

  /** Un seul geste pour tout le panier ; chaque ligne reste modifiable ensuite. */
  appliquerLieuATous(lieuId: number | null): void {
    if (lieuId === null) {
      return;
    }
    for (const l of this.lignesAvecLieu()) {
      this.changerLieuLigne(l, lieuId);
    }
  }

  /** Toute la ligne dans un seul lieu (la repartition eventuelle est abandonnee). */
  changerLieuLigne(l: LignePanier, lieuId: number): void {
    this.parts.update((v) => ({ ...v, [this.clePart(l)]: [{ lieuId, quantite: l.quantite, emporte: 0 }] }));
    this.changerLieuPart(l, 0, lieuId);
  }

  imprimerRetrait(b: BonRetrait): void {
    this.lieuxService.retraitPdf(b.id).subscribe({
      next: (pdf) => this.materiauxService.ouvrirPdf(pdf),
      error: () => this.signaler('Bon de retrait indisponible.')
    });
  }

  /** Bascule : le client emporte tout, ou seulement une partie (rien par defaut, a ajuster ligne par ligne). */
  basculerLivraison(reste: boolean): void {
    this.resteALivrer.set(reste);
    this.emportes.set(reste ? Object.fromEntries(this.lignesARemettre().map((l) => [cle(l), 0])) : {});
  }

  /** Le client n'emporte que ce qui est disponible, dans l'unite de la ligne. */
  maximumEmporte(l: LignePanier): number {
    // Sans arrondi : 233 barres d'une tonne de 270 doivent rester emportables.
    const disponible = this.limiteEmporte(l.article) / (l.conditionnement?.coefficient ?? 1);
    return Math.max(0, Math.min(l.quantite, disponible));
  }

  /**
   * Vendu en tonne, botte ou carton : ce qui est emporte se compte dans l'unite du stock
   * (233 barres d'une tonne de 270), le reste partant avec le bon.
   */
  enBase(l: LignePanier, quantite: number | null): number {
    return arrondi((quantite ?? 0) * (l.conditionnement?.coefficient ?? 1));
  }

  depuisBase(l: LignePanier, base: number | null): number | null {
    return base == null ? null : base / (l.conditionnement?.coefficient ?? 1);
  }

  /** Ce qui part avec le bon de retrait, dans l'unite du stock. */
  resteBaseLieux(l: LignePanier): number {
    return arrondi(this.enBase(l, l.quantite) - this.partsDe(l).reduce((s, p) => s + this.enBase(l, p.emporte), 0));
  }

  uniteBase(l: LignePanier): string {
    return l.article.unite ?? 'unite';
  }

  emporte(l: LignePanier): number {
    return this.emportes()[cle(l)] ?? 0;
  }

  changerEmporte(l: LignePanier, valeur: number | null): void {
    this.emportes.update((e) => ({ ...e, [cle(l)]: valeur }));
  }

  /** Reste a livrer d'un ticket, pour la fenetre de fin de vente. */
  resteDuTicket(t: Ticket): { libelle: string; reste: number }[] {
    return t.lignes
      .map((l) => ({ libelle: l.libelle, reste: l.quantite - (l.quantiteLivree ?? l.quantite) }))
      .filter((l) => l.reste > 0);
  }

  /** Une partie a deja ete emportee : un premier bon existe. */
  aUnBon(t: Ticket): boolean {
    return this.resteDuTicket(t).length > 0 && t.lignes.some((l) => (l.quantiteLivree ?? l.quantite) > 0);
  }

  bonLivraison(t: Ticket): void {
    this.materiauxService.bonsDeLaVente(t.id).subscribe({
      next: (bons) => {
        if (bons.length) {
          this.materiauxService.bonPdf(bons[0].id).subscribe({ next: (pdf) => this.materiauxService.ouvrirPdf(pdf) });
        }
      },
      error: () => this.signaler('Bon de livraison indisponible.')
    });
  }

  /** Bascule comptant / credit : le montant recu suit ce qui est a payer maintenant. */
  basculerCredit(credit: boolean): void {
    this.credit.set(credit);
    if (credit) {
      const minimum = Math.ceil((this.total() * (this.reglages()?.acompteMinimum ?? 0)) / 100);
      this.acompte.set(minimum);
    }
    this.montantRecu.set(this.aPayer());
  }

  changerAcompte(valeur: number | null): void {
    this.acompte.set(valeur);
    this.montantRecu.set(this.aPayer());
  }

  async encaisser(): Promise<void> {
    if (this.enCours() || !this.paiementPossible()) {
      return;
    }
    const montant = (n: number) => `${Math.round(n).toLocaleString('fr-FR')} F`;
    const demande = {
      titre: `Encaisser ${montant(this.aPayer())} ?`,
      message: this.credit()
        ? `Vente a credit de ${montant(this.total())} : ${montant(this.total() - this.duMaintenant())} restent dus par le client.`
        : 'Verifiez le panier et le moyen de paiement : la vente sera enregistree et le stock mis a jour.',
      libelleAction: 'Encaisser'
    };
    // Devis modifie : sa mise a jour part juste avant l'encaissement, sans seconde confirmation.
    const devisAMettreAJour = !!this.devisCharge() && this.devisModifie();
    // Au comptant, la fenetre d'encaissement est deja la verification : pas de seconde question.
    // Une vente a credit (de l'argent reste du) ou un devis a mettre a jour la gardent.
    if (devisAMettreAJour || this.credit()) {
      const accepte = await (devisAMettreAJour ? this.operation.confirmer(demande) : this.operation.demander(demande));
      if (!accepte) {
        return;
      }
    }
    if (this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    const devis = this.devisCharge();
    if (devis) {
      this.encaisserDevis(devis);
      return;
    }
    // Une seule cle pour la vente : si la reponse se perd, sa copie hors ligne la reprend
    // et le serveur reconnait la vente deja enregistree au lieu d'en creer une seconde.
    const cle = this.horsLigne.nouvelleCle();
    // Deja sans connexion : la vente est gardee sur l'appareil sans attendre le delai du reseau.
    if (!this.horsLigne.enLigne() && this.venteHorsLignePossible() === null) {
      this.encaisserHorsLigne(cle);
      return;
    }
    this.service
      .encaisser({
        // Une ligne repartie entre plusieurs lieux part en autant de lignes, chacune avec son lieu.
        lignes: this.panier().flatMap((l) => this.lignesParLieu(l).map((p, i, parts) => ({
          articleId: l.article.id,
          quantite: p.quantite,
          remise: repartirRemise(remiseDe(l), parts.map((x) => prix(l) * x.quantite))[i],
          conditionnementId: l.conditionnement?.id ?? null,
          quantiteLivree: p.quantiteLivree,
          lieuId: p.lieuId
        }))),
        remise: this.remise() || 0,
        modePaiement: this.modeEnvoye(),
        montantRecu: this.modeEnvoye() === 'ESPECES' ? this.montantRecu() : null,
        referencePaiement: this.reference || undefined,
        clientNom: this.clientNom.trim() || undefined,
        sessionId: this.session()?.id,
        commandeEnLigneId: this.commandeEnLigne()?.id ?? null,
        clientId: this.client()?.id ?? null,
        credit: this.credit(),
        acompte: this.credit() ? this.acompte() ?? 0 : null,
        cleHorsLigne: cle,
        sejourId: this.modeEnvoye() === 'CHAMBRE' ? this.chambre.sejourId() : null,
        depot: this.depotUtilise() || null,
        stockConfirme: this.stockConfirme(),
        remisesMasquees: this.materiaux && this.remisesMasquees()
      })
      .subscribe({
        next: (ticket) => {
          this.chambre.sejourId.set(null);
          this.venteTerminee(ticket);
        },
        error: (e) => {
          // Coupure du reseau (ou maintenance) pendant l'encaissement : la vente est gardee sur l'appareil.
          const coupure = erreurReseau(e) && e?.error?.message !== MESSAGE_ANNULATION;
          if (coupure) {
            this.horsLigne.signalerCoupure();
          }
          if (coupure && this.venteHorsLignePossible() === null) {
            this.operation.imposerSucces('Vente gardee sur l\'appareil : elle partira au retour du reseau');
            this.encaisserHorsLigne(cle);
            return;
          }
          this.enCours.set(false);
          this.erreur.set(coupure
            ? `Pas de connexion : ${this.venteHorsLignePossible()}`
            : this.message(e, 'Encaissement impossible.'));
        }
      });
  }

  // ---------------------------------------------------- vente sans connexion

  /**
   * Hors ligne, seule une vente simple au comptoir est possible : en especes,
   * sans compte client ni credit, sans devis, commande en ligne ou reste a livrer.
   * Renvoie la raison du refus, ou null si la vente peut etre gardee.
   */
  venteHorsLignePossible(): string | null {
    if (!this.session()) {
      return 'aucune session de caisse ouverte sur cet appareil';
    }
    if (this.mode() !== 'ESPECES' || this.parCompte()) {
      return 'hors ligne, seules les especes sont acceptees';
    }
    if (this.credit() || this.client()) {
      return 'la vente sur compte client attend le retour du reseau';
    }
    if (this.devisCharge() || this.commandeEnLigne()) {
      return 'un devis ou une commande en ligne s\'encaisse avec le reseau';
    }
    if (this.resteALivrer() || (this.choixLieux() && this.panier().some((l) => l.article.suiviStock
        && (this.partsDe(l).length > 1 || this.lieuLigne(l) !== this.magasin()?.id)))) {
      return 'une livraison en plusieurs fois ou depuis un autre lieu attend le retour du reseau';
    }
    // Le serveur refuserait la vente a la synchronisation, une fois le client parti.
    const plafond = this.options.reglages()?.remiseMaxCaissierPourcent ?? 10;
    const depasse = this.estGestionnaire ? null : remiseAuDelaDuPlafond(this.panier().map((l) => ({
      cle: cle(l), nom: l.article.nom, montant: prix(l) * l.quantite, remise: remiseDe(l)
    })), this.remise() || 0, plafond);
    if (depasse) {
      return `${depasse} depasse les ${plafond} % accordes par un caissier, faites encaisser par le gerant`;
    }
    return null;
  }

  /** Garde la vente sur l'appareil, imprime son ticket provisoire (et ses bons de cuisine au restaurant). */
  private encaisserHorsLigne(cle: string): void {
    const session = this.session();
    const maintenant = new Date().toISOString();
    const numero = this.horsLigne.numeroProvisoire();
    const lignes = this.panier().map((l) => ({
      articleId: l.article.id,
      conditionnementId: l.conditionnement?.id ?? null,
      quantite: l.quantite,
      prixUnitaire: prix(l),
      remise: remiseDe(l),
      libelle: l.conditionnement ? `${l.article.nom} (${l.conditionnement.nom})` : l.article.nom
    }));
    const vente: VenteHorsLigne = {
      cle,
      numeroProvisoire: numero,
      saisieLe: maintenant,
      sessionId: session?.id ?? null,
      lignes,
      remise: this.remise() || 0,
      montantRecu: this.montantRecu(),
      clientNom: this.clientNom.trim() || null,
      total: this.total()
    };
    const garde = this.horsLigne.mettreEnFile(vente);
    const ticket: Ticket = {
      id: 0,
      numero,
      dateVente: maintenant,
      caissierNom: this.vendeur,
      clientNom: vente.clientNom ?? undefined,
      sessionNumero: session?.numero ?? '',
      lignes: lignes.map((l) => ({ articleId: l.articleId, libelle: l.libelle, prixUnitaire: l.prixUnitaire,
        quantite: l.quantite, remise: l.remise, total: l.prixUnitaire * l.quantite - l.remise, conditionnementId: l.conditionnementId })),
      totalBrut: this.totalBrut(),
      remise: vente.remise,
      total: this.total(),
      modePaiement: 'ESPECES',
      modePaiementLibelle: 'Especes',
      montantRecu: this.montantRecu() ?? this.total(),
      monnaieRendue: this.monnaie(),
      statut: 'VALIDEE'
    };
    if (this.restauration) {
      // Les ecrans de cuisine ne recoivent rien sans reseau : le bon s'imprime depuis cet appareil.
      imprimerBonsCuisine([{
        poste: 'Cuisine et bar', type: 'BON', repere: 'Comptoir', numero, date: maintenant, caissier: this.vendeur,
        lignes: lignes.map((l) => ({ quantite: l.quantite, libelle: l.libelle })), note: 'Commande prise hors ligne',
        largeurPapier: 80, copies: 1
      }]);
    }
    this.venteTerminee(ticket);
    this.information.set(garde
      ? `Vente ${numero} gardee sur l'appareil : elle sera enregistree au retour du reseau.`
      : `Vente ${numero} gardee seulement tant que cette page reste ouverte (stockage de l'appareil plein) : `
        + 'ne fermez pas la caisse avant le retour du reseau.');
  }

  /** Devis charge : enregistre d'abord les modifications du panier, puis l'encaisse a ses prix. */
  private encaisserDevis(devis: Devis): void {
    const encaisser = (id: number) =>
      this.materiauxService
        .encaisserDevis(id, {
          modePaiement: this.modeEnvoye(),
          montantRecu: this.modeEnvoye() === 'ESPECES' ? this.montantRecu() : null,
          referencePaiement: this.reference || null,
          sessionId: this.session()?.id,
          credit: this.credit(),
          acompte: this.credit() ? this.acompte() ?? 0 : null,
          depot: this.depotUtilise() || null,
          stockConfirme: this.stockConfirme(),
          remisesMasquees: this.remisesMasquees(),
          emportes: this.resteALivrer() || this.choixLieux()
            ? this.panier().flatMap((l) => {
                if (!l.article.suiviStock) {
                  return [{ articleId: l.article.id, conditionnementId: l.conditionnement?.id ?? null, quantite: l.quantite,
                    lieuId: null, quantiteLieu: null }];
                }
                // Une part par lieu : la ligne du devis est decoupee de la meme facon.
                return this.lignesParLieu(l).map((p) => ({
                  articleId: l.article.id,
                  conditionnementId: l.conditionnement?.id ?? null,
                  quantite: p.quantiteLivree ?? 0,
                  lieuId: p.lieuId,
                  quantiteLieu: p.lieuId === null ? null : p.quantite
                }));
              })
            : null
        })
        .subscribe({
          next: (ticket) => this.venteTerminee(ticket),
          error: (e) => {
            this.enCours.set(false);
            this.erreur.set(this.message(e, 'Encaissement du devis impossible.'));
          }
        });
    if (!this.devisModifie()) {
      encaisser(devis.id);
      return;
    }
    this.materiauxService.modifierDevis(devis.id, this.requeteDevis()).subscribe({
      next: (maj) => {
        this.devisCharge.set(maj);
        this.devisModifie.set(false);
        encaisser(maj.id);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(this.message(e, 'Mise a jour du devis impossible.'));
      }
    });
  }

  private venteTerminee(ticket: Ticket): void {
    this.enCours.set(false);
    this.paiement.set(false);
    this.dernierTicket.set(ticket);
    if (this.affichage.impressionAuto()) {
      this.imprimer(ticket);
    }
    // Entree passe au client suivant ; scanner un produit aussi.
    setTimeout(() => this.boutonClientSuivant()?.nativeElement.focus(), 50);
    this.bonsRetrait.set([]);
    if (this.multiLieux()) {
      this.lieuxService.retraitsDeLaVente(ticket.id).subscribe({ next: (b) => this.bonsRetrait.set(b) });
    }
    this.decompterStock();
    if (this.commandeEnLigne()) {
      this.commandeEnLigne.set(null);
      this.chargerEnLigne();
    }
    this.panier.set([]);
    this.remise.set(0);
    this.clientNom = '';
    this.client.set(null);
    this.credit.set(false);
    this.parCompte.set(false);
    this.echange.set(null);
    this.resteALivrer.set(false);
    this.devisCharge.set(null);
    this.devisModifie.set(false);
    this.noteDevis = '';
    this.vueMobile.set('carte');
    this.sessions.rafraichir();
  }

  imprimer(ticket: Ticket): void {
    // Le parametrage complet porte l'adresse et le NIF imprimes en tete du recu (copie de l'appareil hors ligne).
    // Commerce general : recu en plus gros caracteres, avec la mention de non-reprise des reglages.
    const options = this.materiaux ? { grand: true, mentionNonRetour: this.reglages()?.mentionNonRetour } : {};
    this.horsLigne.avecCopie('societe', this.societeService.lire()).subscribe({
      next: (societe) => imprimerTicket(ticket, societe, options),
      error: () => imprimerTicket(ticket, null, options)
    });
  }

  /** Facture A4 de la vente, ouverte dans un nouvel onglet pour l'imprimer ou l'enregistrer. */
  facture(ticket: Ticket): void {
    this.materiauxService.facturePdf(ticket.id).subscribe({
      next: (pdf) => this.materiauxService.ouvrirPdf(pdf),
      error: () => this.signaler('Facture indisponible.')
    });
  }

  // ------------------------------------------ commandes de la caisse : reimpressions

  readonly fenetreCommandes = signal(false);
  readonly pageCommandes = signal<Page<VenteResume> | null>(null);
  private readonly suiteCommandes = new SuiteDePages();
  readonly commandeOuverte = signal<number | null>(null);
  readonly detailCommande = signal<{ ticket: Ticket; retraits: BonRetrait[]; livraisons: BonLivraison[] } | null>(null);
  readonly erreurCommandes = signal<string | null>(null);
  rechercheCommandes = '';
  private minuterieCommandes?: ReturnType<typeof setTimeout>;

  /** Commandes encaissees sur la session de caisse en cours, les plus recentes d'abord. */
  ouvrirCommandes(): void {
    this.fenetreCommandes.set(true);
    this.commandeOuverte.set(null);
    this.detailCommande.set(null);
    this.erreurCommandes.set(null);
    this.pageCommandes.set(null);
    this.rechercheCommandes = '';
    this.chargerCommandes();
  }

  /** Recherche par numero de commande, nom ou telephone du client, relancee apres la frappe. */
  rechercherCommandes(): void {
    clearTimeout(this.minuterieCommandes);
    this.minuterieCommandes = setTimeout(() => {
      this.commandeOuverte.set(null);
      this.chargerCommandes();
    }, 250);
  }

  suiteDesCommandes(): void {
    if (this.suiteCommandes.demander(this.pageCommandes())) {
      this.chargerCommandes();
    }
  }

  private chargerCommandes(): void {
    const session = this.session();
    if (!session) {
      return;
    }
    this.service.ventes({ sessionId: session.id, q: this.rechercheCommandes, page: this.suiteCommandes.numero() }).subscribe({
      next: (p) => this.pageCommandes.set(cumulerPage(this.pageCommandes(), p)),
      error: (e) => this.erreurCommandes.set(this.message(e, 'Chargement des commandes impossible.'))
    });
  }

  /** Deplie une commande : son ticket et ses bons, prets a reimprimer. */
  deplierCommande(v: VenteResume): void {
    if (this.commandeOuverte() === v.id) {
      this.commandeOuverte.set(null);
      return;
    }
    this.commandeOuverte.set(v.id);
    this.detailCommande.set(null);
    this.erreurCommandes.set(null);
    const sansBons = of([] as never[]);
    forkJoin({
      ticket: this.service.ticket(v.id),
      retraits: this.multiLieux() ? this.lieuxService.retraitsDeLaVente(v.id).pipe(catchError(() => sansBons)) : sansBons,
      livraisons: this.materiaux ? this.materiauxService.bonsDeLaVente(v.id).pipe(catchError(() => sansBons)) : sansBons
    }).subscribe({
      next: (d) => {
        if (this.commandeOuverte() === v.id) {
          this.detailCommande.set(d);
        }
      },
      error: (e) => this.erreurCommandes.set(this.message(e, 'Commande ' + v.numero + ' introuvable.'))
    });
  }

  imprimerLivraison(b: BonLivraison): void {
    this.materiauxService.bonPdf(b.id).subscribe({
      next: (pdf) => this.materiauxService.ouvrirPdf(pdf),
      error: () => this.erreurCommandes.set('Bon de livraison ' + b.numero + ' indisponible.')
    });
  }

  /** Premier produit du client suivant : l'ecran de la vente precedente se ferme seul. */
  private fermerVenteTerminee(): void {
    if (this.dernierTicket()) {
      this.dernierTicket.set(null);
      this.information.set(null);
    }
  }

  nouvelleVente(): void {
    this.dernierTicket.set(null);
    this.information.set(null);
    this.refocaliser();
  }

  // --------------------------------------------- quincaillerie : initialisation

  private initialiserMateriaux(): void {
    this.lieuxService.chargerEtat();
    this.materiauxService.reglages().subscribe({
      next: (r) => {
        this.reglages.set(r);
        if (r.conditionnementsActifs) {
          this.materiauxService.conditionnementsVendables().subscribe({
            next: (liste) => {
              const parProduit = new Map<number, Conditionnement[]>();
              for (const c of liste) {
                parProduit.set(c.articleId, [...(parProduit.get(c.articleId) ?? []), c]);
              }
              this.conditionnements.set(parProduit);
            }
          });
        }
      }
    });
    const parametres = this.route.snapshot.queryParamMap;
    const devisId = Number(parametres.get('devis'));
    if (devisId) {
      this.materiauxService.unDevis(devisId).subscribe({
        next: (d) => this.chargerDevisQuandPret(d),
        error: (e) => this.signaler(this.message(e, 'Devis introuvable.'))
      });
    } else if (parametres.has('nouveauDevis')) {
      this.signaler('Composez le panier, choisissez le client, puis « Enregistrer en devis ».');
    }
  }

  /** Le devis se charge une fois le catalogue lu (ses lignes renvoient aux produits). */
  private chargerDevisQuandPret(d: Devis, essais = 0): void {
    if (this.articles().length === 0 && essais < 20) {
      setTimeout(() => this.chargerDevisQuandPret(d, essais + 1), 250);
      return;
    }
    this.chargerDevis(d);
  }

  // ------------------------------------------------ quincaillerie : conditionnements

  /** Unites de base deja prises dans le panier pour un produit, toutes unites confondues. */
  private unitesPrises(articleId: number): number {
    return this.panier().filter((l) => l.article.id === articleId).reduce((s, l) => s + unitesDeBase(l), 0);
  }

  conditionnementsDe(article: ArticlePdv): Conditionnement[] {
    return this.conditionnements().get(article.id) ?? [];
  }

  /** Un code-barres de conditionnement (le carton, la botte) ajoute directement cette unite. */
  private ajouterConditionnementParCode(code: string, quantite = 1): boolean {
    for (const liste of this.conditionnements().values()) {
      const c = liste.find((x) => x.codeBarres === code);
      if (c) {
        const article = this.articles().find((a) => a.id === c.articleId);
        if (article) {
          this.ajouterLigne(article, c, quantite);
          this.recherche.set('');
          return true;
        }
      }
    }
    return false;
  }

  // ---------------------------------------------------- quincaillerie : client

  chercherClient(valeur: string): void {
    this.rechercheClient.set(valeur);
    clearTimeout(this.minuterieClient);
    if (valeur.trim().length < 2) {
      this.clientsTrouves.set([]);
      return;
    }
    this.minuterieClient = setTimeout(() => {
      this.materiauxService.chercherClients(valeur.trim()).subscribe({
        next: (liste) => this.clientsTrouves.set(liste),
        error: () => this.clientsTrouves.set([])
      });
    }, 250);
  }

  choisirClient(client: ClientPdv): void {
    this.client.set(client);
    this.clientNom = client.nom;
    this.rechercheClient.set('');
    this.clientsTrouves.set([]);
    this.devisModifie.set(true);
    this.refocaliser();
  }

  retirerClient(): void {
    this.client.set(null);
    this.clientNom = '';
    this.credit.set(false);
    this.parCompte.set(false);
    this.devisModifie.set(true);
  }

  clientCree(client: ClientPdv): void {
    this.nouveauClient.set(false);
    this.choisirClient(client);
  }

  /** Apres un versement, la situation du client choisi se met a jour. */
  rafraichirClient(): void {
    const c = this.client();
    if (c) {
      this.materiauxService.client(c.id).subscribe({ next: (maj) => this.client.set(maj) });
    }
  }

  // ------------------------------------------- quincaillerie : retour / echange

  /** Le retour valide du client choisi a laisse un avoir : « Compte client » est propose d'office. */
  avoirAppliquable(): boolean {
    const r = this.echange();
    return !!r && r.statut === 'VALIDE' && this.client()?.id === r.clientId && this.soldeDepot() > 0;
  }

  /** Retour enregistre depuis la caisse : valide, l'echange se poursuit sur le panier. */
  retourEnregistre(r: RetourClient): void {
    this.fenetreRetour.set(false);
    this.echange.set(r);
    if (r.statut === 'VALIDE') {
      this.appliquerRetour(r);
    }
  }

  /** Le gerant a-t-il valide le retour en attente ? */
  verifierRetour(): void {
    const r = this.echange();
    if (!r) {
      return;
    }
    this.materiauxService.retoursDeLaVente(r.venteId).subscribe({
      next: (liste) => {
        const maj = liste.find((x) => x.id === r.id);
        if (!maj) {
          return;
        }
        this.echange.set(maj);
        if (maj.statut === 'VALIDE') {
          this.appliquerRetour(maj);
        }
      },
      error: (e) => this.signaler(e?.error?.message ?? 'Lecture du retour impossible.')
    });
  }

  /** Le client du retour devient celui de la vente, avec son avoir a jour. */
  private appliquerRetour(r: RetourClient): void {
    if (r.montantAvoir <= 0) {
      return;
    }
    this.materiauxService.client(r.clientId).subscribe({
      next: (c) => {
        if (this.client()?.id !== c.id) {
          this.choisirClient(c);
        } else {
          this.client.set(c);
        }
      }
    });
  }

  imprimerRetour(r: RetourClient): void {
    this.materiauxService.retourPdf(r.id).subscribe({
      next: (pdf) => this.materiauxService.ouvrirPdf(pdf),
      error: () => this.signaler('Bon de retour indisponible.')
    });
  }

  // ----------------------------------------------------- quincaillerie : devis

  private requeteDevis(): DevisRequete {
    const devis = this.devisCharge();
    return {
      clientId: this.client()?.id ?? null,
      clientNom: this.client() ? null : this.clientNom.trim() || null,
      lignes: this.panier().map((l) => ({
        articleId: l.article.id,
        conditionnementId: l.conditionnement?.id ?? null,
        quantite: l.quantite,
        remise: remiseDe(l)
      })),
      remise: this.remise() || 0,
      valableJusqu: devis?.valableJusqu ?? null,
      note: this.noteDevis.trim() || null
    };
  }

  /** Enregistre le panier en devis (ou met a jour le devis charge) et propose son impression. */
  enregistrerDevis(): void {
    if (this.panier().length === 0 || this.enregistrementDevis()) {
      return;
    }
    const refusee = this.panier().find((l) => this.remiseRefusee(l));
    if (refusee) {
      this.signaler(`La remise sur ${refusee.article.nom} depasse son prix : corrigez-la avant d'enregistrer le devis.`);
      return;
    }
    if (!this.client() && !this.clientNom.trim()) {
      this.signaler('Indiquez le client du devis (fiche ou nom).');
      return;
    }
    this.enregistrementDevis.set(true);
    const devis = this.devisCharge();
    const requete = this.requeteDevis();
    (devis ? this.materiauxService.modifierDevis(devis.id, requete) : this.materiauxService.creerDevis(requete)).subscribe({
      next: (enregistre) => {
        this.enregistrementDevis.set(false);
        this.materiauxService.devisPdf(enregistre.id).subscribe({
          next: (pdf) => this.materiauxService.ouvrirPdf(pdf)
        });
        this.viderPanier();
        this.signaler(`Devis ${enregistre.numero} enregistre (${enregistre.total.toLocaleString('fr-FR')} F), valable jusqu'au `
          + `${new Date(enregistre.valableJusqu).toLocaleDateString('fr-FR')}.`);
      },
      error: (e) => {
        this.enregistrementDevis.set(false);
        this.signaler(this.message(e, 'Enregistrement du devis impossible.'));
      }
    });
  }

  ouvrirDevis(): void {
    this.rechercheDevis.set('');
    this.fenetreDevis.set(true);
    this.materiauxService.devis({ statut: 'EN_COURS' }).subscribe({
      next: (p) => this.devisOuverts.set(p.content),
      error: () => this.devisOuverts.set([])
    });
  }

  /** Charge un devis dans le panier, a ses prix : il se modifie ou s'encaisse. */
  chargerDevis(resume: Devis): void {
    const appliquer = (d: Devis) => {
      const lignes: LignePanier[] = [];
      for (const l of d.lignes) {
        const article = this.articles().find((a) => a.id === l.articleId);
        if (!article) {
          this.signaler(`${l.libelle} n'est plus en vente : refaites le devis.`);
          return;
        }
        const conditionnement = l.conditionnementId
          ? this.conditionnementsDe(article).find((c) => c.id === l.conditionnementId) ?? null
          : null;
        if (l.conditionnementId && !conditionnement) {
          this.signaler(`Le conditionnement de ${l.libelle} n'est plus vendu : refaites le devis.`);
          return;
        }
        // Le panier affiche le prix garanti par le devis.
        lignes.push({
          article: conditionnement ? article : { ...article, prixVente: l.prixUnitaire },
          conditionnement: conditionnement ? { ...conditionnement, prixVente: l.prixUnitaire } : null,
          quantite: l.quantite,
          remise: l.remise > 0 ? { valeur: l.remise, pourcent: false } : undefined
        });
      }
      this.panier.set(lignes);
      this.remise.set(d.remise);
      this.noteDevis = d.note ?? '';
      this.clientNom = d.clientNom;
      this.client.set(null);
      if (d.clientId) {
        this.materiauxService.client(d.clientId).subscribe({ next: (c) => this.client.set(c) });
      }
      this.devisCharge.set(d);
      this.devisModifie.set(false);
      this.fenetreDevis.set(false);
      this.vueMobile.set('commande');
      if (d.expire) {
        this.signaler(`Le devis ${d.numero} a expire : un gerant doit le prolonger avant l'encaissement.`);
      }
    };
    if (resume.lignes?.length) {
      appliquer(resume);
    } else {
      this.materiauxService.unDevis(resume.id).subscribe({ next: appliquer });
    }
  }

  /** Quitte le devis charge sans le modifier. */
  quitterDevis(): void {
    this.viderPanier();
    this.router.navigate([], { queryParams: {} });
  }

  // ------------------------------------------------------------- interne

  /** Le stock affiche suit les ventes du poste sans recharger tout le catalogue. */
  private decompterStock(): void {
    const vendus = new Map<number, number>();
    for (const l of this.panier()) {
      vendus.set(l.article.id, (vendus.get(l.article.id) ?? 0) + unitesDeBase(l));
    }
    this.articles.update((liste) =>
      liste.map((a) =>
        a.suiviStock && vendus.has(a.id) ? { ...a, stockDisponible: a.stockDisponible - (vendus.get(a.id) ?? 0) } : a
      )
    );
  }

  private signaler(message: string): void {
    this.information.set(message);
    this.refocaliser();
  }

  captureDouchette(e: KeyboardEvent): void {
    const fenetreOuverte = this.paiement() || this.fenetreEnLigne() || !!this.choixUnite() || this.fenetreDevis()
      || this.nouveauClient() || !!this.compteOuvert();
    if (!fenetreOuverte && !this.fenetreCommandes() && !this.fenetreRetour() && this.raccourci(e)) {
      return;
    }
    // Fenetre d'encaissement : F9 valide, comme le bouton ; F6, F7, F8 changent le moyen de paiement.
    if (this.paiement() && e.key === 'F9') {
      e.preventDefault();
      void this.encaisser();
      return;
    }
    const modeTouche = MODES_PAR_TOUCHE[e.key];
    if (this.paiement() && modeTouche) {
      e.preventDefault();
      if (!this.compteSuffit() && (this.horsLigne.enLigne() || modeTouche === 'ESPECES')) {
        this.choisirMode(modeTouche);
      }
      return;
    }
    // Vente terminee : F9 ou Echap passent au client suivant.
    if (this.dernierTicket() && (e.key === 'F9' || e.key === 'Escape')) {
      e.preventDefault();
      this.nouvelleVente();
      return;
    }
    this.douchette.touche(e, !fenetreOuverte);
  }

  /** F2 : recherche ; F9 : encaisser ; Echap : vider la recherche. Vrai si la touche est prise. */
  private raccourci(e: KeyboardEvent): boolean {
    if (e.key === 'F2') {
      e.preventDefault();
      this.saisie()?.nativeElement.focus();
      return true;
    }
    if (e.key === 'F9' || MODES_PAR_TOUCHE[e.key]) {
      e.preventDefault();
      if (this.session() && this.panier().length > 0) {
        void this.ouvrirPaiement(MODES_PAR_TOUCHE[e.key] ?? 'ESPECES');
      }
      return true;
    }
    if (e.key === 'Escape' && this.recherche()) {
      this.saisir('');
      return true;
    }
    return false;
  }

  private refocaliser(): void {
    // Sur telephone, le clavier ne doit pas surgir a chaque produit touche.
    if (window.matchMedia('(min-width: 821px)').matches) {
      setTimeout(() => this.saisie()?.nativeElement.focus());
    }
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
