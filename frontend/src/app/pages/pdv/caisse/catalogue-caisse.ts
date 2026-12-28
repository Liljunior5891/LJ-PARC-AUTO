import { Injectable, computed, inject, signal } from '@angular/core';
import { Conditionnement } from '../../../core/models/materiaux';
import { ArticlePdv, CategoriePdv } from '../../../core/models/pdv';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { PdvService } from '../../../core/services/pdv.service';
import { normaliserCodeBarres } from '../../../shared/code-barres';
import { LignePanier, unitesDeBase } from './ligne-panier';

/** « 3*ciment » ou « 3* » : quantite et reste de la recherche ; sans prefixe, quantite 1. */
export function decouperQuantite(valeur: string): { quantite: number; terme: string } {
  const m = /^\s*(\d+(?:[.,]\d+)?)\s*\*\s*(.*)$/.exec(valeur ?? '');
  if (!m) {
    return { quantite: 1, terme: valeur ?? '' };
  }
  const quantite = Number(m[1].replace(',', '.'));
  return { quantite: quantite > 0 ? quantite : 1, terme: m[2] };
}

/** Les produits proposes a la caisse, leurs unites de vente et la recherche parmi eux. */
@Injectable()
export class CatalogueCaisse {
  private readonly service = inject(PdvService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly horsLigne = inject(PdvHorsLigneService);

  readonly articles = signal<ArticlePdv[]>([]);
  readonly categories = signal<CategoriePdv[]>([]);
  /** Conditionnements vendables, par produit. */
  private readonly conditionnements = signal<Map<number, Conditionnement[]>>(new Map());
  readonly categorieChoisie = signal<number | null>(null);
  readonly recherche = signal('');
  /** « 3* » tape avant le scan ou le produit : quantite ajoutee d'un coup (1 sinon). */
  readonly quantiteSaisie = computed(() => decouperQuantite(this.recherche()).quantite);

  readonly affiches = computed(() => {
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

  /** Catalogue et categories gardes sur l'appareil : la caisse vend encore sans connexion. */
  charger(): void {
    this.horsLigne.avecCopie('catalogue', this.service.catalogueCaisse()).subscribe({ next: (a) => this.articles.set(a) });
    this.horsLigne.avecCopie('categories', this.service.categories())
      .subscribe({ next: (c) => this.categories.set(c.filter((x) => x.actif)) });
  }

  chargerConditionnements(): void {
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

  article(id?: number): ArticlePdv | undefined {
    return this.articles().find((a) => a.id === id);
  }

  conditionnementsDe(article: ArticlePdv): Conditionnement[] {
    return this.conditionnements().get(article.id) ?? [];
  }

  /** Conditionnement (le carton, la botte) qui porte ce code-barres, avec son produit. */
  conditionnementParCode(code: string): { article: ArticlePdv; conditionnement: Conditionnement } | null {
    for (const liste of this.conditionnements().values()) {
      const conditionnement = liste.find((x) => x.codeBarres === code);
      const article = conditionnement && this.article(conditionnement.articleId);
      if (article) {
        return { article, conditionnement };
      }
    }
    return null;
  }

  /** Le stock affiche suit les ventes du poste sans recharger tout le catalogue. */
  decompter(lignes: LignePanier[]): void {
    const vendus = new Map<number, number>();
    for (const l of lignes) {
      vendus.set(l.article.id, (vendus.get(l.article.id) ?? 0) + unitesDeBase(l));
    }
    this.articles.update((liste) =>
      liste.map((a) =>
        a.suiviStock && vendus.has(a.id) ? { ...a, stockDisponible: a.stockDisponible - (vendus.get(a.id) ?? 0) } : a
      )
    );
  }
}
