import { Injectable, inject, signal } from '@angular/core';
import { DetailCompte, FormulaireCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { OptionSelect } from '../../../shared/select-recherche';
import { SuiviComptes } from './suivi-comptes';

interface SaisiePerimetre { articles: { id: number; libelle: string }[]; categories: { id: number; libelle: string }[]; }

/** Les produits et categories d'un compte. */
@Injectable()
export class ProduitsCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly suivi = inject(SuiviComptes);

  readonly formulaire = signal<FormulaireCompte | null>(null);
  readonly saisiePerimetre = signal<SaisiePerimetre | null>(null);

  modifierPerimetre(d: DetailCompte): void {
    this.suivi.erreurSaisie.set(null);
    this.service.formulaire(d.compte.id).subscribe({
      next: (f) => {
        this.formulaire.set(f);
        this.saisiePerimetre.set({
          articles: d.perimetre.filter((p) => p.articleId).map((p) => ({ id: p.articleId!, libelle: p.articleNom ?? '' })),
          categories: d.perimetre.filter((p) => p.categorieId).map((p) => ({ id: p.categorieId!, libelle: p.categorieNom ?? '' }))
        });
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  optionsCategories(s: SaisiePerimetre): OptionSelect[] {
    const pris = new Set(s.categories.map((c) => c.id));
    return (this.formulaire()?.categories ?? []).filter((c) => !pris.has(c.id)).map((c) => ({ valeur: c.id, libelle: c.libelle }));
  }

  optionsArticles(s: SaisiePerimetre): OptionSelect[] {
    const pris = new Set(s.articles.map((a) => a.id));
    return (this.formulaire()?.articles ?? []).filter((a) => !pris.has(a.id)).map((a) => ({ valeur: a.id, libelle: a.libelle }));
  }

  ajouterCategorie(s: SaisiePerimetre, id: number | null): void {
    const c = (this.formulaire()?.categories ?? []).find((x) => x.id === id);
    if (c) {
      s.categories = [...s.categories, c];
    }
  }

  ajouterArticle(s: SaisiePerimetre, id: number | null): void {
    const a = (this.formulaire()?.articles ?? []).find((x) => x.id === id);
    if (a) {
      s.articles = [...s.articles, a];
    }
  }

  retirerCategorie(s: SaisiePerimetre, id: number): void {
    s.categories = s.categories.filter((c) => c.id !== id);
  }

  retirerArticle(s: SaisiePerimetre, id: number): void {
    s.articles = s.articles.filter((a) => a.id !== id);
  }

  enregistrerPerimetre(): void {
    const s = this.saisiePerimetre();
    const d = this.suivi.detail();
    if (!s || !d || this.suivi.envoi()) {
      return;
    }
    this.suivi.envoi.set(true);
    this.service.perimetre(d.compte.id, s.articles.map((a) => a.id), s.categories.map((c) => c.id)).subscribe({
      next: (nouveau) => {
        this.suivi.envoi.set(false);
        this.saisiePerimetre.set(null);
        this.suivi.detail.set(nouveau);
        this.suivi.succes.set('Produits du compte enregistres ; le stock qui change de compte suit au cout d\'achat.');
        this.suivi.charger();
      },
      error: (e) => this.suivi.echec(e)
    });
  }
}
