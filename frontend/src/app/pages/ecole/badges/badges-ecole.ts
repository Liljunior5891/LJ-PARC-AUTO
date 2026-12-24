import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Badge, PlancheBadges, TypeBadge } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { imprimerBadges } from '../../../shared/badges-ecole';
import { Modale } from '../../../shared/modale';
import { Onglet, OngletsInclines } from '../../../shared/onglets-inclines';
import { reduirePhoto } from '../../../shared/photo-article';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Badges des eleves d'une classe, des professeurs et du personnel : photo, puis impression au format carte. */
@Component({
  selector: 'app-badges-ecole',
  imports: [FormsModule, DatePipe, ChoixEcole, Modale, OngletsInclines],
  templateUrl: './badges-ecole.html',
  styleUrls: ['../_ecole.scss', './badges-ecole.scss']
})
export class BadgesEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);

  readonly onglets: Onglet[] = [
    { id: 'ELEVE', libelle: 'Élèves' }, { id: 'PROF', libelle: 'Professeurs' }, { id: 'PERSONNEL', libelle: 'Personnel' }
  ];
  readonly type = signal<TypeBadge>('ELEVE');
  readonly planche = signal<PlancheBadges | null>(null);
  readonly recherche = signal('');
  readonly choisis = signal<Set<string>>(new Set());
  readonly erreur = signal<string | null>(null);
  readonly edition = signal<{ id: number | null; nom: string; fonction: string } | null>(null);
  /** Une reponse arrivee apres un changement de classe ou d'onglet est ignoree. */
  private demande = 0;

  readonly badges = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return (this.planche()?.badges ?? []).filter((b) => !q || `${b.nom} ${b.numero} ${b.fonction}`.toLowerCase().includes(q));
  });
  readonly sansPhoto = computed(() => this.badges().filter((b) => !b.photo).length);
  /** Les badges coches, sinon tous ceux de la liste. */
  readonly aImprimer = computed(() => {
    const coches = this.badges().filter((b) => this.choisis().has(this.cle(b)));
    return coches.length ? coches : this.badges();
  });

  cle(b: Badge): string {
    return `${b.porteur}-${b.id}`;
  }

  ouvrir(type: string): void {
    this.type.set(type as TypeBadge);
    this.charger();
  }

  charger(): void {
    const etablissement = this.ctx.etablissement();
    const demande = ++this.demande;
    this.choisis.set(new Set());
    this.planche.set(null);
    this.erreur.set(null);
    if (!etablissement || (this.type() === 'ELEVE' && !this.ctx.classeId())) {
      return;
    }
    this.service.badges(etablissement.id, this.type(), this.type() === 'ELEVE' ? this.ctx.classeId() : null).subscribe({
      next: (p) => demande === this.demande && this.planche.set(p),
      error: (e) => demande === this.demande && this.erreur.set(e?.error?.message ?? 'Chargement des badges impossible.')
    });
  }

  cocher(b: Badge): void {
    const s = new Set(this.choisis());
    if (!s.delete(this.cle(b))) {
      s.add(this.cle(b));
    }
    this.choisis.set(s);
  }

  async choisirPhoto(b: Badge, champ: HTMLInputElement): Promise<void> {
    const fichier = champ.files?.[0];
    champ.value = '';
    if (!fichier) {
      return;
    }
    try {
      this.enregistrerPhoto(b, await reduirePhoto(fichier, 360));
    } catch (e) {
      this.erreur.set((e as Error).message);
    }
  }

  enregistrerPhoto(b: Badge, photo: string | null): void {
    this.erreur.set(null);
    this.service.photoBadge(b, photo).subscribe({
      next: () => this.planche.update((p) => p && ({ ...p, badges: p.badges.map((x) => (this.cle(x) === this.cle(b) ? { ...x, photo } : x)) })),
      error: (e) => this.erreur.set(e?.error?.message ?? `Photo de ${b.nom} non enregistrée.`)
    });
  }

  enregistrerPersonnel(): void {
    const v = this.edition();
    const etablissement = this.ctx.etablissement();
    if (!v || !etablissement) {
      return;
    }
    this.service.enregistrerPersonnel(v.id, { etablissementId: etablissement.id, nom: v.nom, fonction: v.fonction }).subscribe({
      next: () => {
        this.edition.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  retirer(b: Badge): void {
    this.service.retirerPersonnel(b.id).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  imprimer(): void {
    const p = this.planche();
    if (p) {
      imprimerBadges({ ...p, badges: this.aImprimer() }, this.type(), this.ctx.annee()?.libelle ?? '');
    }
  }
}
