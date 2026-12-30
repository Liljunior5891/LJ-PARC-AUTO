import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { Page } from '../../../core/models/models';
import { BilanImport } from '../../../core/models/rapport';
import {
  ArticlePdv,
  ArticleRequete,
  CategoriePdv,
  UNITES_MESURE
} from '../../../core/models/pdv';
import { reduirePhoto } from '../../../shared/photo-article';
import { AuthService } from '../../../core/auth/auth.service';
import { MarketplaceService } from '../../../core/services/marketplace.service';
import { PdvService } from '../../../core/services/pdv.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { ExportPdv } from '../../../shared/export-pdv';
import { ImportPdv, messageImport } from '../../../shared/import-pdv';
import { Modale } from '../../../shared/modale';
import { normaliserCodeBarres } from '../../../shared/code-barres';
import { FenetreCategorie } from '../../../shared/fenetre-categorie';
import { GaleriePhotos } from '../../../shared/galerie-photos';
import { OptionSelect, SelectRecherche } from '../../../shared/select-recherche';

/** Autre unite de vente du produit : choisie dans la liste, ou saisie si elle n'y figure pas. */
interface LigneUniteVente {
  id?: number | null;
  /** Valeur choisie dans la liste, ou « autre » pour une saisie libre. */
  choix: string;
  nom: string;
  coefficient: number | null;
  prixVente: number | null;
  codeBarres: string;
}

/** Ingredient d'une recette en cours de saisie. */
interface LigneRecetteSaisie {
  ingredientId: number | null;
  quantite: number | null;
}
import { SuiteDePages, SuiteListe, cumulerPage } from '../../../shared/suite-liste';
import { SaisieNombre } from '../../../shared/saisie-nombre';

/** Valeurs du formulaire d'article, nombres compris ; null pour un champ vide. */
interface FormulaireArticle {
  code: string;
  codeBarres: string;
  nom: string;
  categorieId: number | null;
  prixVente: number | null;
  prixAchat: number | null;
  unite: string;
  suiviStock: boolean;
  stockInitial: number | null;
  seuilAlerte: number | null;
  image: string | null;
  /** Point de vente avec Marketplace : vendu aussi dans la boutique en ligne. */
  venteEnLigne: boolean;
  /** Restaurant : achete pour les recettes, jamais vendu. */
  ingredient: boolean;
}

const VIDE: FormulaireArticle = {
  code: '', codeBarres: '', nom: '', categorieId: null, prixVente: null, prixAchat: null,
  unite: '', suiviStock: true, stockInitial: null, seuilAlerte: null, image: null, venteEnLigne: false, ingredient: false
};

/**
 * Catalogue du point de vente : articles, prix, codes-barres et categories.
 * La liste s'exporte en Excel, PDF ou CSV et s'importe depuis un tableur ;
 * chaque produit suivi en stock ouvre sa fiche de stock.
 */
@Component({
  selector: 'app-articles-pdv',
  imports: [SaisieNombre, SuiteListe, FormsModule, DecimalPipe, RouterLink, Modale, ExportPdv, ImportPdv, GaleriePhotos, FenetreCategorie, SelectRecherche],
  templateUrl: './articles.html',
  styleUrl: './articles.scss'
})
export class ArticlesPdv implements OnInit {
  private readonly service = inject(PdvService);
  readonly page = signal<Page<ArticlePdv> | null>(null);

  // Point de vente et Marketplace : chaque produit se met en vente en ligne depuis cette liste.
  private readonly marketplace = inject(MarketplaceService);
  readonly avecEnLigne = inject(AuthService).aModule('MARKETPLACE');
  /** Autres photos montrees dans la boutique en ligne (galerie de l'offre). */
  readonly photosEnLigne = signal<string[]>([]);
  private photosInitiales = '[]';
  /** Publication en ligne par article (absent : jamais publie). */
  readonly enLigne = signal<Map<number, boolean>>(new Map());
  filtreEnLigne: '' | 'oui' | 'non' = '';
  readonly categories = signal<CategoriePdv[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly importOuvert = signal(false);

  recherche = '';
  categorieId: number | null = null;
  filtreStock = false;
  masquerArchives = true;
  private readonly suite = new SuiteDePages();

  // Fiche article
  readonly edition = signal<ArticlePdv | 'nouveau' | null>(null);
  formulaire: FormulaireArticle = { ...VIDE };
  readonly erreurFormulaire = signal<string | null>(null);
  /** Fenetre de creation d'une categorie, ouverte par-dessus la fiche. */
  readonly nouvelleCategorie = signal(false);
  /** Unites du formulaire : la liste commune, plus celle de l'article si elle n'en fait pas partie (saisie ancienne, import). */
  unites = UNITES_MESURE;

  // Quincaillerie : autres unites de vente du produit (tonne, botte, carton), si l'administrateur les a activees.
  private readonly materiauxService = inject(MateriauxService);
  private readonly materiaux = inject(AuthService).estMateriaux();
  readonly conditionnementsActifs = signal(false);
  conditionnements: LigneUniteVente[] = [];
  private conditionnementsInitiaux = '[]';

  // Restaurant et bar : recette du plat, dont le cout est celui des ingredients.
  readonly restaurant = inject(AuthService).estRestauration();
  recette: LigneRecetteSaisie[] = [];
  private recetteInitiale = '[]';
  readonly ingredients = signal<ArticlePdv[]>([]);
  readonly optionsIngredients = signal<OptionSelect[]>([]);

  /** Valeur de la liste qui ouvre la saisie libre du nom de l'unite. */
  readonly AUTRE_UNITE = '__autre__';
  /** Unites proposees pour les autres unites de vente, puis « Autre » pour une unite absente de la liste. */
  readonly optionsUnitesVente: OptionSelect[] = [
    ...UNITES_MESURE.map((u) => ({ valeur: u.valeur, libelle: u.libelle })),
    { valeur: this.AUTRE_UNITE, libelle: 'Autre (saisir le nom)...' }
  ];

  /** Nom enregistre pour une unite de la liste : son libelle sans l'abreviation (« Tonne (t) » donne « Tonne »). */
  private nomUnite(valeur: string): string {
    const libelle = UNITES_MESURE.find((u) => u.valeur === valeur)?.libelle ?? valeur;
    return libelle.replace(/\s*\(.*\)\s*$/, '');
  }

  /** Unite de la liste qui correspond a un nom deja enregistre ; sinon « Autre », avec le nom garde tel quel. */
  private choixDuNom(nom: string): string {
    const cle = nom.trim().toLowerCase();
    const trouvee = UNITES_MESURE.find((u) =>
      u.valeur.toLowerCase() === cle || this.nomUnite(u.valeur).toLowerCase() === cle || u.libelle.toLowerCase() === cle);
    return trouvee ? trouvee.valeur : this.AUTRE_UNITE;
  }

  choisirUniteVente(ligne: LigneUniteVente, choix: string | number | null): void {
    ligne.choix = String(choix ?? '');
    ligne.nom = ligne.choix === this.AUTRE_UNITE ? '' : this.nomUnite(ligne.choix);
  }

  ngOnInit(): void {
    this.chargerCategories();
    this.charger();
    this.chargerEnLigne();
    // Quincaillerie : les conditionnements ne s'editent que si l'administrateur les a actives.
    if (this.materiaux) {
      this.materiauxService.reglages().subscribe({ next: (r) => this.conditionnementsActifs.set(r.conditionnementsActifs) });
    }
  }

  ajouterConditionnement(): void {
    this.conditionnements = [...this.conditionnements, { choix: '', nom: '', coefficient: null, prixVente: null, codeBarres: '' }];
  }

  retirerConditionnement(index: number): void {
    this.conditionnements = this.conditionnements.filter((_, i) => i !== index);
  }

  /** Enregistre les conditionnements de l'article s'ils ont change ; les lignes incompletes sont ignorees. */
  private sauverConditionnements(articleId: number): void {
    if (!this.conditionnementsActifs() || JSON.stringify(this.conditionnements) === this.conditionnementsInitiaux) {
      return;
    }
    const liste = this.conditionnements
      .filter((c) => c.nom.trim() && (c.coefficient ?? 0) > 0 && c.prixVente !== null && c.prixVente >= 0)
      .map((c) => ({
        id: c.id ?? null,
        nom: c.nom.trim(),
        coefficient: Number(c.coefficient),
        prixVente: Number(c.prixVente),
        codeBarres: normaliserCodeBarres(c.codeBarres) || null
      }));
    this.materiauxService.enregistrerConditionnements(articleId, liste).subscribe({
      error: (e) => this.erreur.set(this.message(e, 'Article enregistre, mais ses autres unites de vente n\'ont pas pu l\'etre.'))
    });
  }

  ajouterIngredient(): void {
    this.recette = [...this.recette, { ingredientId: null, quantite: null }];
  }

  retirerIngredient(index: number): void {
    this.recette = this.recette.filter((_, i) => i !== index);
  }

  ingredientDe(ligne: LigneRecetteSaisie): ArticlePdv | undefined {
    return this.ingredients().find((a) => a.id === ligne.ingredientId);
  }

  coutLigne(ligne: LigneRecetteSaisie): number {
    return (ligne.quantite ?? 0) * (this.ingredientDe(ligne)?.prixAchat ?? 0);
  }

  coutRecette(): number {
    return this.recette.reduce((s, l) => s + this.coutLigne(l), 0);
  }

  /** Ingredients choisis sans cout d'achat connu : le cout du plat est alors sous-estime. */
  ingredientsSansCout(): string {
    return this.recette.map((l) => this.ingredientDe(l)).filter((a) => a && !a.prixAchat).map((a) => a!.nom).join(', ');
  }

  private lectureRecette?: Subscription;

  /** Produits suivis en stock et sans recette : ingredients, mais aussi une boisson vendue seule et en cocktail. */
  private preparerRecette(article?: ArticlePdv): void {
    // Une reponse en retard remplirait la fiche d'un autre article.
    this.lectureRecette?.unsubscribe();
    this.lectureRecette = new Subscription();
    this.recette = [];
    this.recetteInitiale = '[]';
    if (!this.restaurant) {
      return;
    }
    this.lectureRecette.add(this.service.articles({ actif: true, size: 1000 }).subscribe({
      next: (p) => {
        const choix = p.content.filter((a) => a.suiviStock && !a.recette && a.id !== article?.id);
        this.ingredients.set(choix);
        this.optionsIngredients.set(choix.map((a) => ({
          valeur: a.id, libelle: a.nom, detail: a.unite ? `compte en ${a.unite}` : undefined
        })));
      }
    }));
    if (article?.recette) {
      this.lectureRecette.add(this.service.recette(article.id).subscribe({
        next: (lignes) => {
          this.recette = lignes.map((l) => ({ ingredientId: l.ingredientId, quantite: l.quantite }));
          this.recetteInitiale = JSON.stringify(this.recette);
        },
        error: (e) => this.erreurFormulaire.set(this.message(e, 'Chargement de la recette impossible.'))
      }));
    }
  }

  private sauverRecette(articleId: number): void {
    if (JSON.stringify(this.recette) === this.recetteInitiale) {
      return;
    }
    const lignes = this.recette.map((l) => ({ ingredientId: l.ingredientId!, quantite: Number(l.quantite) }));
    this.service.enregistrerRecette(articleId, lignes).subscribe({
      next: () => this.charger(),
      error: (e) => {
        this.succes.set(null);
        this.erreur.set('Article enregistre, mais pas sa recette : ' + this.message(e, 'reessayez.'));
      }
    });
  }

  chargerEnLigne(): void {
    if (!this.avecEnLigne) {
      return;
    }
    this.marketplace.articlesEnLigne().subscribe({
      next: (liste) => this.enLigne.set(new Map(liste.map((a) => [a.articleId, a.publiee])))
    });
  }

  /** En ligne ou retire de la boutique, d'un clic. */
  basculerEnLigne(article: ArticlePdv): void {
    const publiee = !this.enLigne().get(article.id);
    this.marketplace.publierArticle(article.id, publiee).subscribe({
      next: (r) => {
        this.enLigne.update((carte) => new Map(carte).set(r.articleId, r.publiee));
        if (this.filtreEnLigne) {
          this.charger();
        }
      },
      error: (e) => this.erreur.set(this.message(e, 'Publication en ligne impossible.'))
    });
  }

  importTermine(bilan: BilanImport): void {
    this.importOuvert.set(false);
    this.succes.set(messageImport(bilan));
    this.charger();
  }

  filtrer(): void {
    this.charger();
  }

  /** Bas de la liste atteint : la page suivante rejoint les lignes deja affichees. */
  changerPage(): void {
    if (this.suite.demander(this.page())) {
      this.charger();
    }
  }

  charger(): void {
    this.service
      .articles({
        q: this.recherche,
        categorieId: this.categorieId ?? undefined,
        actif: this.masquerArchives ? true : undefined,
        stockBas: this.filtreStock,
        enLigne: this.filtreEnLigne === '' ? undefined : this.filtreEnLigne === 'oui',
        page: this.suite.numero()
      })
      .subscribe({
        next: (page) => this.page.set(cumulerPage(this.page(), page)),
        error: () => this.erreur.set('Chargement des articles impossible.')
      });
  }

  ouvrir(article?: ArticlePdv): void {
    this.erreurFormulaire.set(null);
    this.formulaire = article
      ? {
          code: article.code,
          codeBarres: article.codeBarres ?? '',
          nom: article.nom,
          categorieId: article.categorieId ?? null,
          prixVente: article.prixVente,
          prixAchat: article.prixAchat ?? null,
          unite: article.unite ?? '',
          suiviStock: article.suiviStock,
          stockInitial: null,
          seuilAlerte: article.seuilAlerte ?? null,
          image: article.image ?? null,
          venteEnLigne: !!this.enLigne().get(article.id),
          ingredient: !!article.ingredient
        }
      : { ...VIDE };
    this.preparerUnites();
    this.photosEnLigne.set([]);
    this.photosInitiales = '[]';
    this.conditionnements = [];
    this.conditionnementsInitiaux = '[]';
    this.preparerRecette(article);
    if (article && this.conditionnementsActifs()) {
      this.materiauxService.conditionnementsDuProduit(article.id).subscribe({
        next: (liste) => {
          this.conditionnements = liste
            .filter((c) => c.actif)
            .map((c) => ({ id: c.id, choix: this.choixDuNom(c.nom), nom: c.nom, coefficient: c.coefficient, prixVente: c.prixVente,
              codeBarres: c.codeBarres ?? '' }));
          this.conditionnementsInitiaux = JSON.stringify(this.conditionnements);
        }
      });
    }
    if (article && this.avecEnLigne && this.enLigne().get(article.id)) {
      this.marketplace.photosArticle(article.id).subscribe({
        next: (r) => {
          this.photosEnLigne.set(r.photos);
          this.photosInitiales = JSON.stringify(r.photos);
        }
      });
    }
    this.edition.set(article ?? 'nouveau');
  }

  /** Aligne l'unite de l'article sur la liste (« KG » devient « kg ») ; une unite inconnue reste proposee, pour ne pas la perdre. */
  private preparerUnites(): void {
    const unite = this.formulaire.unite.trim();
    const connue = UNITES_MESURE.find((u) => u.valeur.toLowerCase() === unite.toLowerCase());
    this.formulaire.unite = connue?.valeur ?? unite;
    this.unites = unite && !connue ? [{ valeur: unite, libelle: unite }, ...UNITES_MESURE] : UNITES_MESURE;
  }

  enregistrer(): void {
    const f = this.formulaire;
    if (f.ingredient) {
      // Jamais vendu : pas de prix a saisir.
      f.prixVente ??= 0;
    }
    if (!f.nom.trim() || f.prixVente === null || f.prixVente < 0) {
      this.erreurFormulaire.set('Le nom et un prix de vente positif sont obligatoires.');
      return;
    }
    // Une ligne ajoutee puis laissee vide ne compte pas ; a moitie remplie, elle fausserait le cout.
    this.recette = this.recette.filter((l) => l.ingredientId !== null || l.quantite !== null);
    if (this.recette.some((l) => l.ingredientId === null || !((l.quantite ?? 0) > 0))) {
      this.erreurFormulaire.set('Recette : choisissez chaque ingredient et indiquez sa quantite.');
      return;
    }
    const avecRecette = this.recette.length > 0;
    // Recette changee : le serveur ecrit le cout du plat avec elle, seulement s'il l'accepte.
    const recetteInchangee = JSON.stringify(this.recette) === this.recetteInitiale;
    const edite = this.edition();
    const suiviStock = avecRecette && edite === 'nouveau' ? false : f.suiviStock || f.ingredient;
    const requete: ArticleRequete = {
      code: f.code.trim() || undefined,
      codeBarres: normaliserCodeBarres(f.codeBarres) || undefined,
      nom: f.nom.trim(),
      categorieId: f.categorieId,
      prixVente: f.prixVente,
      prixAchat: avecRecette && recetteInchangee ? Math.round(this.coutRecette() * 1e6) / 1e6 : f.prixAchat,
      unite: f.unite.trim() || undefined,
      suiviStock,
      stockInitial: suiviStock ? f.stockInitial : null,
      seuilAlerte: suiviStock ? f.seuilAlerte : null,
      image: f.image,
      ingredient: f.ingredient
    };
    const appel = edite && edite !== 'nouveau'
      ? this.service.modifierArticle(edite.id, requete)
      : this.service.creerArticle(requete);
    appel.subscribe({
      next: (article) => {
        this.edition.set(null);
        this.succes.set(`Article ${article.nom} enregistre (${article.code}).`);
        this.sauverConditionnements(article.id);
        this.sauverRecette(article.id);
        // Vente en ligne choisie dans la fiche : publiee ou retiree de la boutique si elle a change.
        // Les autres photos suivent la vente en ligne : envoyees seulement si elles ont change.
        const photos = JSON.stringify(this.photosEnLigne()) !== this.photosInitiales ? this.photosEnLigne() : undefined;
        if (this.avecEnLigne && (f.venteEnLigne !== !!this.enLigne().get(article.id) || (f.venteEnLigne && photos))) {
          this.marketplace.publierArticle(article.id, f.venteEnLigne, f.venteEnLigne ? photos : undefined).subscribe({
            next: (r) => {
              this.enLigne.update((carte) => new Map(carte).set(r.articleId, r.publiee));
              this.charger();
            },
            error: (e) => this.erreur.set(this.message(e, 'Article enregistre, mais la vente en ligne n\'a pas pu etre modifiee.'))
          });
          return;
        }
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(this.message(e, "Enregistrement de l'article impossible."))
    });
  }

  archiver(article: ArticlePdv): void {
    this.service.archiverArticle(article.id).subscribe({
      next: () => {
        this.succes.set(`${article.nom} retire de la caisse.`);
        this.charger();
      },
      error: (e) => this.erreur.set(this.message(e, 'Archivage impossible.'))
    });
  }

  reactiver(article: ArticlePdv): void {
    this.service
      .modifierArticle(article.id, {
        ...article,
        categorieId: article.categorieId ?? null,
        actif: true
      })
      .subscribe({ next: () => this.charger(), error: (e) => this.erreur.set(this.message(e, 'Reactivation impossible.')) });
  }

  /** La categorie creee rejoint les listes et s'applique au produit en cours de saisie. */
  categorieCreee(categorie: CategoriePdv): void {
    this.nouvelleCategorie.set(false);
    this.categories.update((liste) => [...liste, categorie]);
    this.formulaire = { ...this.formulaire, categorieId: categorie.id };
  }

  couleurCategorie(id: number | null): string {
    return this.categories().find((c) => c.id === id)?.couleur ?? '#8a94a0';
  }

  iconeCategorie(id: number | null): string {
    return this.categories().find((c) => c.id === id)?.icone ?? '📷';
  }

  /** La photo est reduite ici, avant l'envoi : quelques dizaines de Ko au lieu de plusieurs Mo. */
  choisirPhoto(evenement: Event): void {
    const champ = evenement.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    champ.value = '';
    if (!fichier) {
      return;
    }
    reduirePhoto(fichier).then(
      (image) => (this.formulaire = { ...this.formulaire, image }),
      (e: Error) => this.erreurFormulaire.set(e.message)
    );
  }

  retirerPhoto(): void {
    this.formulaire = { ...this.formulaire, image: null };
  }

  private chargerCategories(): void {
    this.service.categories().subscribe({ next: (c) => this.categories.set(c) });
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
