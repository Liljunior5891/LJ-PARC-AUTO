import { Injectable, inject, signal } from '@angular/core';
import { CategorieCharge } from '../../core/models/finance';
import { ChargesParcService } from '../../core/services/charges-parc.service';
import { MessagesDepenses } from './messages-depenses';

/** Les categories des charges generales. */
@Injectable()
export class CategoriesCharge {
  private readonly charges = inject(ChargesParcService);
  private readonly messages = inject(MessagesDepenses);

  readonly categoriesCharge = signal<CategorieCharge[]>([]);
  readonly categorieOuverte = signal<CategorieCharge | 'nouvelle' | null>(null);
  fc = { nom: '', icone: '', actif: true };

  chargerCategories(): void {
    this.charges.categories().subscribe({ next: (c) => this.categoriesCharge.set(c) });
  }

  ouvrirCategorie(c: CategorieCharge | 'nouvelle'): void {
    this.messages.erreurModale.set(null);
    this.fc = c === 'nouvelle' ? { nom: '', icone: '', actif: true } : { nom: c.nom, icone: c.icone ?? '', actif: c.actif };
    this.categorieOuverte.set(c);
  }

  enregistrerCategorie(): void {
    const c = this.categorieOuverte();
    this.charges.enregistrerCategorie(c === 'nouvelle' || c === null ? null : c.id,
      { nom: this.fc.nom.trim(), icone: this.fc.icone.trim() || undefined, actif: this.fc.actif }).subscribe({
      next: (r) => {
        this.categorieOuverte.set(null);
        this.messages.succes.set(`Categorie ${r.nom} enregistree.`);
        this.chargerCategories();
      },
      error: (e) => this.messages.erreurModale.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimerCategorie(c: CategorieCharge): void {
    this.charges.supprimerCategorie(c.id).subscribe({
      next: () => {
        this.messages.succes.set(`Categorie ${c.nom} supprimee.`);
        this.chargerCategories();
      },
      error: (e) => this.messages.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }
}
