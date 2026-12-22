import { Injectable, computed, inject, signal } from '@angular/core';
import { Component, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { Etablissement, StructureEtablissement } from '../../core/models/examen';
import { EcoleService } from '../../core/services/ecole.service';
import { ExamenService } from '../../core/services/examen.service';
import { SelecteurEtablissement } from '../examen/selecteur-etablissement';

/**
 * Etablissement, annee, classe et periode choisis, gardes d'un ecran a l'autre
 * du module Ecole. La structure est celle de Nova Examen.
 */
@Injectable({ providedIn: 'root' })
export class ContexteEcole {
  private readonly examen = inject(ExamenService);
  private readonly ecole = inject(EcoleService);
  private readonly auth = inject(AuthService);
  /** Prof seul : il ne voit que les classes ou il enseigne (null = toutes). */
  private readonly classesDuProf = signal<Set<number> | null>(null);

  readonly structure = signal<StructureEtablissement | null>(null);
  readonly anneeId = signal<number | null>(null);
  readonly classeId = signal<number | null>(null);
  readonly periodeId = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);

  readonly etablissement = computed(() => this.structure()?.etablissement ?? null);
  readonly annees = computed(() => this.structure()?.annees ?? []);
  readonly annee = computed(() => this.annees().find((a) => a.id === this.anneeId()) ?? null);
  readonly classes = computed(() => (this.structure()?.classes ?? [])
    .filter((c) => c.anneeId === this.anneeId() && c.actif && (!this.classesDuProf() || this.classesDuProf()!.has(c.id))));
  readonly classe = computed(() => this.classes().find((c) => c.id === this.classeId()) ?? null);
  readonly periodes = computed(() => this.annee()?.periodes ?? []);
  readonly matieres = computed(() => (this.structure()?.matieres ?? []).filter((m) => m.actif));

  /** Charge la structure de l'etablissement et garde les choix encore valables. */
  charger(e: Etablissement | null, apres?: () => void): void {
    if (!e) {
      this.structure.set(null);
      apres?.();
      return;
    }
    if (!this.auth.aRole('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT')) {
      this.ecole.mesCours().subscribe((l) => {
        this.classesDuProf.set(new Set(l.map((c) => c.classeId)));
        this.ajuster();
        apres?.();
      });
    }
    this.examen.structure(e.id).subscribe({
      next: (s) => {
        this.structure.set(s);
        if (!s.annees.some((a) => a.id === this.anneeId())) {
          this.anneeId.set((s.annees.find((a) => a.courante) ?? s.annees[0])?.id ?? null);
        }
        this.ajuster();
        apres?.();
      },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Chargement de la structure impossible.')
    });
  }

  choisirAnnee(id: number): void {
    this.anneeId.set(id);
    this.ajuster();
  }

  /** Classe et periode par defaut : la premiere classe, la periode du jour. */
  ajuster(): void {
    if (!this.classes().some((c) => c.id === this.classeId())) {
      this.classeId.set(this.classes()[0]?.id ?? null);
    }
    if (!this.periodes().some((p) => p.id === this.periodeId())) {
      const auj = new Date().toISOString().slice(0, 10);
      const p = this.periodes().find((x) => x.debut <= auj && auj <= x.fin) ?? this.periodes()[0];
      this.periodeId.set(p?.id ?? null);
    }
  }
}

/** Bandeau de choix : etablissement, annee, et selon l'ecran classe et periode. */
@Component({
  selector: 'app-choix-ecole',
  imports: [FormsModule, SelecteurEtablissement],
  template: `
    <div class="choix-ecole">
      <app-selecteur-etablissement (change)="ctx.charger($event, change.emit.bind(change))" />
      @if (ctx.annees().length > 1) {
        <label class="champ"><span>Année</span>
          <select [ngModel]="ctx.anneeId()" (ngModelChange)="ctx.choisirAnnee($event); change.emit()">
            @for (a of ctx.annees(); track a.id) { <option [ngValue]="a.id">{{ a.libelle }}</option> }
          </select>
        </label>
      }
      @if (avecClasse()) {
        <label class="champ"><span>Classe</span>
          <select [ngModel]="ctx.classeId()" (ngModelChange)="ctx.classeId.set($event); change.emit()">
            @if (classeFacultative()) { <option [ngValue]="null">Toutes les classes</option> }
            @for (c of ctx.classes(); track c.id) { <option [ngValue]="c.id">{{ c.nom }}</option> }
          </select>
        </label>
      }
      @if (avecPeriode()) {
        <label class="champ"><span>Période</span>
          <select [ngModel]="ctx.periodeId()" (ngModelChange)="ctx.periodeId.set($event); change.emit()">
            @for (p of ctx.periodes(); track p.id) { <option [ngValue]="p.id">{{ p.libelle }}</option> }
          </select>
        </label>
      }
      <ng-content />
    </div>
    @if (ctx.structure() && !ctx.annees().length) {
      <div class="message vide">Aucune année scolaire : créez-la dans Établissements et classes.</div>
    } @else if (ctx.structure() && avecClasse() && !ctx.classes().length) {
      <div class="message vide">Aucune classe pour cette année : créez-les dans Établissements et classes.</div>
    }
  `,
  styles: [`
    .choix-ecole { display: flex; flex-wrap: wrap; gap: .75rem; align-items: flex-end; margin-bottom: 1rem; }
    .choix-ecole .champ { margin: 0; min-width: 160px; }
  `]
})
export class ChoixEcole {
  readonly ctx = inject(ContexteEcole);
  readonly avecClasse = input(true);
  readonly classeFacultative = input(false);
  readonly avecPeriode = input(false);
  readonly change = output<void>();
}
