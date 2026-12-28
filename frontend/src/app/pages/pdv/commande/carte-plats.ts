import { Injectable, computed, signal } from '@angular/core';
import { ArticlePdv, CategoriePdv } from '../../../core/models/pdv';
import { GroupeOptions } from '../../../core/models/restauration';
import { normaliserCodeBarres } from '../../../shared/code-barres';

/** La carte : articles, categories, recherche et options des plats. */
@Injectable()
export class CartePlats {
  readonly articles = signal<ArticlePdv[]>([]);
  readonly categories = signal<CategoriePdv[]>([]);
  readonly categorieChoisie = signal<number | null>(null);
  readonly recherche = signal('');

  /** Cuissons et supplements regles par le gerant. */
  readonly groupesOptions = signal<GroupeOptions[]>([]);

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

  optionsDe(articleId: number): GroupeOptions[] {
    const categorie = this.article(articleId)?.categorieId;
    return categorie ? this.groupesOptions().filter((g) => g.categorieIds.includes(categorie)) : [];
  }

  private readonly parArticle = computed(() => new Map(this.articles().map((a) => [a.id, a])));

  article(id: number): ArticlePdv | undefined {
    return this.parArticle().get(id);
  }
}
