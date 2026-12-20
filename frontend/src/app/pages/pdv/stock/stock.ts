import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Page } from '../../../core/models/models';
import {
  ArticlePdv,
  CommandeFournisseurDetail,
  CommandeFournisseurResume,
  LIBELLES_ETAT_PAIEMENT,
  LIBELLES_ORIGINE_LOT,
  LIBELLES_STATUT_COMMANDE_FOURNISSEUR,
  LotsArticle,
  MouvementStock,
  StatutCommandeFournisseur,
  TYPES_MOUVEMENT_MANUELS,
  TypeMouvementStock
} from '../../../core/models/pdv';
import { AuthService } from '../../../core/auth/auth.service';
import { LieuxService } from '../../../core/services/lieux.service';
import { PdvService } from '../../../core/services/pdv.service';
import { AchatsService } from '../../../core/services/achats.service';
import { Modale } from '../../../shared/modale';
import { FormulaireCommande } from './formulaire-commande';
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { SaisieNombre } from '../../../shared/saisie-nombre';

/**
 * Reapprovisionnement du point de vente : les commandes passees aux
 * fournisseurs (receptionnees plus tard pour entrer en stock), les produits
 * sous leur seuil d'alerte, et l'historique des mouvements avec la saisie des
 * sorties et des pertes.
 */
@Component({
  selector: 'app-stock-pdv',
  imports: [SaisieNombre, SuiteListe, FormsModule, DecimalPipe, DatePipe, RouterLink, Modale, FormulaireCommande],
  templateUrl: './stock.html',
  styleUrl: './stock.scss'
})
export class StockPdv implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly service = inject(PdvService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly lieuxService = inject(LieuxService);
  private readonly achats = inject(AchatsService);
  /** Avec des entrepots, un mouvement concerne un lieu. */
  readonly lieux = computed(() => this.lieuxService.etat()?.lieux ?? []);
  lieuId: number | null = null;

  readonly onglet = signal<'commandes' | 'mouvements' | 'lots'>('commandes');
  readonly ongletsPage: { id: 'commandes' | 'mouvements' | 'lots'; libelle: string; icone: string }[] = [
    { id: 'commandes', libelle: 'Commandes', icone: '🧾' },
    { id: 'mouvements', libelle: 'Mouvements de stock', icone: '⇅' },
    { id: 'lots', libelle: "Lots et cout d'achat", icone: '📦' }
  ];
  readonly libellesStatut = LIBELLES_STATUT_COMMANDE_FOURNISSEUR;
  readonly libellesPaiement = LIBELLES_ETAT_PAIEMENT;
  readonly commandes = signal<Page<CommandeFournisseurResume> | null>(null);
  readonly filtreStatut = signal<StatutCommandeFournisseur | null>(null);
  private readonly suiteCommandes = new SuiteDePages();
  /** Formulaire de nouvelle commande, eventuellement prerempli des produits sous leur seuil. */
  readonly nouvelleCommande = signal<ArticlePdv[] | null>(null);

  /** L'inventaire se fait sur sa feuille de comptage, a l'ecran Inventaire. */
  readonly types = TYPES_MOUVEMENT_MANUELS.filter((t) => t.valeur !== 'INVENTAIRE');
  readonly mouvements = signal<Page<MouvementStock> | null>(null);
  readonly alertes = signal<ArticlePdv[]>([]);
  readonly articles = signal<ArticlePdv[]>([]);
  readonly succes = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);
  /** Erreur d'impression d'un bon depuis la liste des commandes. */
  readonly erreurCommandes = signal<string | null>(null);

  articleFiltre: number | null = null;
  private readonly suite = new SuiteDePages();

  /** Onglet Lots : le cout d'achat de chaque arrivage d'un produit. */
  readonly libellesOrigine = LIBELLES_ORIGINE_LOT;
  articleLots: number | null = null;
  readonly lots = signal<LotsArticle | null>(null);
  /** Lot dont part la prochaine vente : le plus ancien encore entame (liste du plus recent au plus ancien). */
  readonly lotEnCours = computed(() => {
    const ouverts = (this.lots()?.lots ?? []).filter((l) => l.quantiteRestante > 0);
    return ouverts.length ? ouverts[ouverts.length - 1].id : null;
  });

  readonly saisie = signal(false);
  articleId: number | null = null;
  type: TypeMouvementStock = 'ENTREE';
  quantite: number | null = null;
  coutUnitaire: number | null = null;
  motif = '';

  readonly aideType = computed(() => this.types.find((t) => t.valeur === this.typeChoisi())?.aide ?? '');
  private readonly typeChoisi = signal<TypeMouvementStock>('ENTREE');

  ngOnInit(): void {
    if (this.auth.estMateriaux()) {
      this.lieuxService.chargerEtat();
    }
    this.chargerCommandes();
    this.charger();
    this.service.articles({ stockBas: true, actif: true, size: 50 }).subscribe({
      next: (p) => {
        this.alertes.set(p.content);
        // Venue des alertes de la barre du haut (meme depuis cette page) : la commande s'ouvre preremplie.
        this.route.queryParamMap.subscribe((parametres) => {
          const commander = parametres.get('commander');
          if (!commander) {
            return;
          }
          const produits = commander === 'tout' ? this.alertes() : this.alertes().filter((a) => a.id === Number(commander));
          if (produits.length > 0) {
            this.nouvelleCommande.set(produits);
          } else if (commander !== 'tout') {
            // Ingredient manquant sans seuil d'alerte : il n'est pas dans la liste des stocks bas.
            this.service.article(Number(commander)).subscribe({
              next: (a) => this.nouvelleCommande.set([a]),
              error: () => this.erreur.set('Cet article est introuvable.')
            });
          }
          void this.router.navigate([], { queryParams: {}, replaceUrl: true });
        });
      }
    });
    // Liste des articles suivis, pour la saisie d'un mouvement et le filtre.
    this.service.articles({ actif: true, size: 500 }).subscribe({
      next: (p) => this.articles.set(p.content.filter((a) => a.suiviStock))
    });
  }

  charger(): void {
    this.service.mouvements(this.articleFiltre ?? undefined, this.suite.numero()).subscribe({
      next: (p) => this.mouvements.set(cumulerPage(this.mouvements(), p)),
      error: () => this.erreur.set('Chargement des mouvements impossible.')
    });
  }

  chargerLots(): void {
    this.lots.set(null);
    if (!this.articleLots) {
      return;
    }
    this.service.lots(this.articleLots).subscribe({
      next: (l) => this.lots.set(l),
      error: () => this.erreur.set('Chargement des lots impossible.')
    });
  }

  uniteDe(id: number | null): string {
    return this.articles().find((a) => a.id === id)?.unite || 'unite(s)';
  }

  // ------------------------------------------------------------ commandes

  chargerCommandes(): void {
    this.service.commandesFournisseurs(this.filtreStatut(), this.suiteCommandes.numero()).subscribe({
      next: (p) => this.commandes.set(cumulerPage(this.commandes(), p)),
      error: () => this.erreur.set('Chargement des commandes impossible.')
    });
  }

  filtrerCommandes(statut: StatutCommandeFournisseur | null): void {
    this.filtreStatut.set(statut);
    this.chargerCommandes();
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  changerPageCommandes(): void {
    if (this.suiteCommandes.demander(this.commandes())) {
      this.chargerCommandes();
    }
  }

  ouvrirCommande(c: CommandeFournisseurResume): void {
    void this.router.navigate(['/pdv/stock/commandes', c.id]);
  }

  /** Imprime le bon de commande ou le bon de livraison sans ouvrir la commande. */
  imprimer(evenement: Event, c: CommandeFournisseurResume, piece: 'commande' | 'livraison'): void {
    evenement.stopPropagation();
    this.erreurCommandes.set(null);
    const pdf = piece === 'commande' ? this.achats.bonCommande(c.id) : this.achats.bonLivraison(c.id);
    pdf.subscribe({
      next: (fichier) => this.achats.ouvrirPdf(fichier),
      error: () => this.erreurCommandes.set(
        `${piece === 'commande' ? 'Bon de commande' : 'Bon de livraison'} de ${c.numero} indisponible.`)
    });
  }

  commandeEnregistree(detail: CommandeFournisseurDetail): void {
    this.nouvelleCommande.set(null);
    void this.router.navigate(['/pdv/stock/commandes', detail.resume.id], { queryParams: { nouvelle: 1 } });
  }

  // ------------------------------------------------------------ mouvements

  filtrer(): void {
    this.charger();
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  changerPage(): void {
    if (this.suite.demander(this.mouvements())) {
      this.charger();
    }
  }

  ouvrirSaisie(article?: ArticlePdv, type: TypeMouvementStock = 'ENTREE'): void {
    this.articleId = article?.id ?? null;
    this.changerType(type);
    this.quantite = null;
    this.coutUnitaire = article?.prixAchat ?? null;
    this.motif = '';
    this.lieuId = this.lieux()[0]?.id ?? null;
    this.erreur.set(null);
    this.saisie.set(true);
  }

  changerType(type: TypeMouvementStock): void {
    this.type = type;
    this.typeChoisi.set(type);
  }

  stockDe(id: number | null): number | undefined {
    return this.articles().find((a) => a.id === id)?.stockActuel;
  }

  enregistrer(): void {
    if (!this.articleId || this.quantite === null || this.quantite < 0) {
      this.erreur.set("Choisissez l'article et indiquez une quantite.");
      return;
    }
    this.service
      .saisirMouvement({
        articleId: this.articleId,
        type: this.type,
        quantite: this.quantite,
        coutUnitaire: this.type === 'ENTREE' ? this.coutUnitaire : null,
        motif: this.motif || undefined,
        lieuId: this.lieuId
      })
      .subscribe({
        next: (m) => {
          this.saisie.set(false);
          this.succes.set(`${m.typeLibelle} enregistree : ${m.articleNom}, stock ${m.stockApres}.`);
          this.articles.update((liste) =>
            liste.map((a) => (a.id === m.articleId ? { ...a, stockActuel: m.stockApres, stockDisponible: m.stockApres - a.stockReserve } : a))
          );
          this.alertes.update((liste) =>
            liste
              .map((a) => (a.id === m.articleId ? { ...a, stockActuel: m.stockApres, stockDisponible: m.stockApres - a.stockReserve } : a))
              .filter((a) => a.seuilAlerte == null || a.stockDisponible <= a.seuilAlerte)
          );
          this.charger();
        },
        error: (e) =>
          this.erreur.set((e as { error?: { message?: string } })?.error?.message ?? 'Enregistrement impossible.')
      });
  }
}
