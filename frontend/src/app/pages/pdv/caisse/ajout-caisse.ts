import { Injectable, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { Conditionnement } from '../../../core/models/materiaux';
import { ArticlePdv } from '../../../core/models/pdv';
import { PdvService } from '../../../core/services/pdv.service';
import { normaliserCodeBarres } from '../../../shared/code-barres';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse, decouperQuantite } from './catalogue-caisse';
import { LignePanier, arrondi, unitesDeBase } from './ligne-panier';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';
import { StockCaisse } from './stock-caisse';

/** Mettre un produit au panier, touche ou lu a la douchette, dans la limite de ce que le stock permet. */
@Injectable()
export class AjoutCaisse {
  private readonly service = inject(PdvService);
  private readonly panier = inject(PanierCaisse);
  private readonly catalogue = inject(CatalogueCaisse);
  private readonly stock = inject(StockCaisse);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly avis = inject(AvisCaisse);

  /** Un produit arrive : l'ecran de la vente precedente se ferme. */
  readonly debut = new Subject<void>();
  /** Produit dont on choisit l'unite de vente (sac, tonne...). */
  readonly choixUnite = signal<ArticlePdv | null>(null);
  /** Quantite tapee (« 3* ») en attente du choix de l'unite ; 1 le reste du temps. */
  private multiplicateur = 1;

  /** Ajoute le produit (ou le conditionnement) dont le code-barres est exactement dans la recherche. */
  ajouterSiCodeComplet(): boolean {
    const { quantite, terme } = decouperQuantite(this.catalogue.recherche());
    const valeur = normaliserCodeBarres(terme);
    if (valeur.length < 4) {
      return false;
    }
    if (this.ajouterConditionnementParCode(valeur, quantite)) {
      return true;
    }
    const article = this.catalogue.articles().find((a) => a.codeBarres === valeur);
    if (!article) {
      return false;
    }
    this.ajouterEtVider(article, quantite);
    return true;
  }

  /** Entree dans la recherche : un code lu a la douchette, ou le seul produit filtre. */
  valider(): void {
    const { quantite, terme } = decouperQuantite(this.catalogue.recherche());
    const valeur = normaliserCodeBarres(terme);
    if (!valeur || this.ajouterConditionnementParCode(valeur, quantite)) {
      return;
    }
    const exact = this.catalogue.articles().find(
      (a) => a.codeBarres === valeur || a.code.toLowerCase() === valeur.toLowerCase()
    );
    const filtres = this.catalogue.affiches();
    const trouve = exact ?? (filtres.length === 1 ? filtres[0] : undefined);
    if (trouve) {
      this.ajouterEtVider(trouve, quantite);
      return;
    }
    // Code absent du catalogue charge (produit cree depuis) : le serveur tranche.
    this.service.articleParCode(valeur).subscribe({
      next: (article) => {
        this.catalogue.articles.update((liste) => [...liste, article]);
        this.ajouterEtVider(article, quantite);
      },
      error: () => this.avis.signaler(`Aucun produit pour « ${valeur} »`)
    });
  }

  private ajouterEtVider(article: ArticlePdv, quantite: number): void {
    this.ajouter(article, quantite);
    this.catalogue.recherche.set('');
  }

  /** Un code-barres de conditionnement (le carton, la botte) ajoute directement cette unite. */
  private ajouterConditionnementParCode(code: string, quantite: number): boolean {
    const trouve = this.catalogue.conditionnementParCode(code);
    if (!trouve) {
      return false;
    }
    this.ajouterLigne(trouve.article, trouve.conditionnement, quantite);
    this.catalogue.recherche.set('');
    return true;
  }

  /**
   * Produit touche ou lu. En quincaillerie, un produit vendu sous plusieurs
   * unites (sac, tonne) fait d'abord choisir l'unite.
   */
  ajouter(article: ArticlePdv, quantite = 1): void {
    // Produit touche apres avoir tape « 3* » : la quantite s'applique et la recherche se vide.
    const saisie = decouperQuantite(this.catalogue.recherche());
    if (quantite === 1 && saisie.quantite > 1 && !saisie.terme) {
      quantite = saisie.quantite;
      this.catalogue.recherche.set('');
    }
    this.debut.next();
    if (this.catalogue.conditionnementsDe(article).length > 0) {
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
    this.debut.next();
    // Sans quantite donnee : celle tapee avant le choix de l'unite (1 sinon).
    const nombre = quantite ?? this.multiplicateur;
    this.multiplicateur = 1;
    const besoin = (conditionnement?.coefficient ?? 1) * nombre + this.panier.unitesPrises(article.id);
    if (article.suiviStock && besoin > article.stockDisponible && !this.stock.depassementPermis(article, besoin)) {
      this.avis.signaler(`Stock insuffisant pour ${article.nom}${conditionnement ? ' (' + conditionnement.nom + ')' : ''}`);
      return;
    }
    if (article.suiviStock && this.reglages.materiaux && besoin > article.stockDisponible) {
      this.avis.information.set(this.stock.avertissement(article, besoin));
    }
    this.panier.ajouter({ article, conditionnement, quantite: nombre });
    this.avis.information.set(null);
    this.avis.focusDemande.next();
  }

  /** Choix de l'unite abandonne : la quantite tapee ne reste pas en attente. */
  fermerChoixUnite(): void {
    this.choixUnite.set(null);
    this.multiplicateur = 1;
  }

  changerQuantite(ligne: LignePanier, quantite: number): void {
    const saisie = quantite;
    quantite = arrondi(saisie);
    if (Math.abs(saisie - quantite) > 1e-6) {
      this.avis.signaler(`Trois chiffres au plus après la virgule : ${String(quantite).replace('.', ',')} est retenu pour ${ligne.article.nom}`);
    }
    if (!quantite || quantite <= 0) {
      this.retirer(ligne);
      return;
    }
    const coefficientLigne = ligne.conditionnement?.coefficient ?? 1;
    const besoinLigne = this.panier.unitesPrises(ligne.article.id) - unitesDeBase(ligne) + quantite * coefficientLigne;
    if (ligne.article.suiviStock && this.reglages.materiaux && besoinLigne > ligne.article.stockDisponible
        && this.stock.depassementPermis(ligne.article, besoinLigne)) {
      this.avis.information.set(this.stock.avertissement(ligne.article, besoinLigne));
    } else if (ligne.article.suiviStock && !this.stock.surArrivagePermis()) {
      const coefficient = ligne.conditionnement?.coefficient ?? 1;
      const autres = this.panier.unitesPrises(ligne.article.id) - unitesDeBase(ligne);
      const plafond = this.reglages.materiaux ? this.stock.physique(ligne.article) : ligne.article.stockDisponible;
      const maximum = Math.floor(((plafond - autres) / coefficient) * 1000) / 1000;
      if (quantite > maximum) {
        this.avis.signaler(`Seulement ${ligne.article.stockDisponible} ${ligne.article.unite ?? ''} de ${ligne.article.nom} disponible(s)`);
        quantite = Math.max(0, maximum);
        if (quantite <= 0) {
          this.retirer(ligne);
          return;
        }
      }
    }
    this.panier.fixerQuantite(ligne, quantite);
  }

  retirer(ligne: LignePanier): void {
    this.panier.retirer(ligne);
    this.avis.focusDemande.next();
  }
}
