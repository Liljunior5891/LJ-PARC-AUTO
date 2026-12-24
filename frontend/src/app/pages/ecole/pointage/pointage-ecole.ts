import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { JourneePointage, Passage, SensPointage } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { normaliserBadge } from '../../../shared/code-barres';
import { IconeTrait } from '../../../shared/icone-trait';
import { LecteurCamera } from '../../../shared/lecteur-camera';
import { Onglet, OngletsInclines } from '../../../shared/onglets-inclines';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Entree de l'ecole : chaque badge lu enregistre une arrivee ou une sortie ; retards et absents du jour. */
@Component({
  selector: 'app-pointage-ecole',
  imports: [FormsModule, IconeTrait, LecteurCamera, OngletsInclines, ChoixEcole],
  templateUrl: './pointage-ecole.html',
  styleUrls: ['../_ecole.scss', './pointage-ecole.scss'],
  host: { '(document:keydown)': 'reprendreLaMain($event)' }
})
export class PointageEcolePage {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  private readonly champ = viewChild<ElementRef<HTMLInputElement>>('champ');

  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');
  readonly jour = signal(this.aujourdhui);
  readonly estAujourdhui = computed(() => this.jour() === this.aujourdhui);
  readonly sens = signal<SensPointage>('ENTREE');
  readonly journee = signal<JourneePointage | null>(null);
  readonly dernier = signal<Passage | null>(null);
  readonly refus = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly onglet = signal('passages');
  code = '';
  /** Une reponse arrivee apres un changement de classe ou de date est ignoree. */
  private demande = 0;
  private premier = true;

  readonly aNoter = computed(() => (this.journee()?.nonPointes ?? []).filter((e) => !e.absenceNotee).length);
  readonly personnel = computed(() => new Set((this.journee()?.passages ?? []).filter((p) => !p.eleve && p.sens === 'ENTREE').map((p) => p.numero)).size);
  readonly onglets = computed<Onglet[]>(() => [
    { id: 'passages', libelle: 'Passages', compteur: this.journee()?.passages.length },
    { id: 'manquants', libelle: 'Non arrivés', compteur: this.journee()?.nonPointes.length }
  ]);

  charger(): void {
    if (this.premier) {
      // A l'entree, toutes les classes passent : on ne reprend pas la classe de l'ecran precedent.
      this.premier = false;
      this.ctx.classeId.set(null);
    }
    const e = this.ctx.etablissement();
    const demande = ++this.demande;
    if (!e || !this.jour()) {
      this.journee.set(null);
      return;
    }
    this.service.journeePointage(e.id, this.jour(), this.ctx.classeId()).subscribe({
      next: (j) => demande === this.demande && this.journee.set(j),
      error: (x) => demande === this.demande && this.erreur.set(x?.error?.message ?? 'Chargement impossible.')
    });
  }

  changerSens(s: SensPointage): void {
    this.sens.set(s);
    this.champ()?.nativeElement.focus();
  }

  /** La douchette tape au clavier : hors d'un champ, ses touches reviennent dans la zone du badge. */
  reprendreLaMain(e: KeyboardEvent): void {
    const cible = e.target as HTMLElement | null;
    if (e.key.length === 1 && e.key !== ' ' && !e.ctrlKey && !e.altKey && !e.metaKey && !cible?.closest('input, textarea, select, .select2-container')) {
      this.champ()?.nativeElement.focus();
    }
  }

  pointer(lu: string): void {
    const e = this.ctx.etablissement();
    const code = normaliserBadge(lu);
    this.code = '';
    if (!e || !code) {
      return;
    }
    this.service.pointer(e.id, code, this.sens()).subscribe({
      next: (p) => {
        this.refus.set(null);
        this.dernier.set(p);
        this.charger();
      },
      error: (x) => {
        this.dernier.set(null);
        this.refus.set(x?.error?.message ?? `Badge ${code} non enregistré : vérifiez la connexion et repassez-le.`);
      }
    });
  }

  marquerAbsents(): void {
    const e = this.ctx.etablissement();
    if (!e) {
      return;
    }
    this.erreur.set(null);
    this.service.marquerAbsents(e.id, this.ctx.classeId()).subscribe({
      next: (r) => {
        this.succes.set(r.absents ? `${r.absents} élève(s) marqué(s) absent(s).` : "Personne à marquer : pas de cours commencé pour les élèves non arrivés.");
        this.charger();
      },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
