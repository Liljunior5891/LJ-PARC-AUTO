import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CategoriePdv } from '../../../core/models/pdv';
import { GroupeOptions } from '../../../core/models/restauration';
import { PdvService } from '../../../core/services/pdv.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';

/** Cuissons, piment et supplements proposes pour les plats, par categorie de la carte. */
@Component({
  selector: 'app-options-plats-pdv',
  imports: [DecimalPipe, FormsModule, Modale, SaisieNombre],
  templateUrl: './options-plats.html',
  styleUrls: ['../caisses/caisses.scss', './options-plats.scss']
})
export class OptionsPlatsPdv implements OnInit {
  private readonly service = inject(RestaurationService);
  private readonly pdv = inject(PdvService);

  readonly groupes = signal<GroupeOptions[] | null>(null);
  readonly categories = signal<CategoriePdv[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly edition = signal<GroupeOptions | 'nouveau' | null>(null);
  private readonly parId = computed(() => new Map(this.categories().map((c) => [c.id, c])));

  f = { nom: '', choixUnique: true, categorieIds: new Set<number>(), choix: [] as { libelle: string; prix: number | null }[] };

  ngOnInit(): void {
    this.charger();
    this.pdv.categories().subscribe({
      next: (c) => this.categories.set(c),
      error: () => this.erreur.set('Chargement des categories impossible.')
    });
  }

  categorie(id: number): CategoriePdv | undefined {
    return this.parId().get(id);
  }

  ouvrir(groupe?: GroupeOptions): void {
    this.f = {
      nom: groupe?.nom ?? '',
      choixUnique: groupe?.choixUnique ?? true,
      categorieIds: new Set(groupe?.categorieIds ?? []),
      choix: groupe ? groupe.choix.map((c) => ({ libelle: c.libelle, prix: c.prix || null })) : [{ libelle: '', prix: null }]
    };
    this.erreurFormulaire.set(null);
    this.edition.set(groupe ?? 'nouveau');
  }

  ajouterChoix(): void {
    this.f.choix.push({ libelle: '', prix: null });
  }

  retirerChoix(rang: number): void {
    this.f.choix.splice(rang, 1);
  }

  basculer(id: number): void {
    if (!this.f.categorieIds.delete(id)) {
      this.f.categorieIds.add(id);
    }
  }

  complet(): boolean {
    return !!this.f.nom.trim() && this.f.categorieIds.size > 0 && this.f.choix.some((c) => c.libelle.trim());
  }

  enregistrer(): void {
    const edition = this.edition();
    if (!edition || !this.complet()) {
      return;
    }
    const requete = {
      nom: this.f.nom.trim(),
      choixUnique: this.f.choixUnique,
      categorieIds: [...this.f.categorieIds],
      choix: this.f.choix.filter((c) => c.libelle.trim()).map((c) => ({ libelle: c.libelle.trim(), prix: c.prix ?? 0 }))
    };
    this.service.enregistrerOptions(requete, edition === 'nouveau' ? undefined : edition.id).subscribe({
      next: () => {
        this.edition.set(null);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(groupe: GroupeOptions): void {
    this.service.supprimerOptions(groupe.id).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private charger(): void {
    this.service.options().subscribe({
      next: (g) => {
        this.groupes.set(g);
        this.erreur.set(null);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement des options impossible.')
    });
  }
}
