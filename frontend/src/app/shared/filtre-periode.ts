import { Component, computed, input, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PERIODES, Periode, datesDePeriode, periodeDesDates } from './periodes';

/**
 * Filtre de periode commun a tout Nova : une liste (aujourd'hui, hier, cette semaine,
 * la semaine derniere, ce mois, le mois dernier, ...), et les deux dates libres quand
 * on choisit « Entre deux dates ». Les dates restent celles de l'ecran, liees en
 * deux sens : {@code <app-filtre-periode [(du)]="debut" [(au)]="fin" (choisi)="filtrer()" />}.
 */
@Component({
  selector: 'app-filtre-periode',
  imports: [FormsModule],
  host: { class: 'filtre-periode' },
  template: `
    <div class="choix-periode">
      <select [ngModel]="affichee()" (ngModelChange)="choisir($event)" [disabled]="desactive()"
              [attr.aria-label]="libelle()">
        @for (p of periodes(); track p.valeur) { <option [ngValue]="p.valeur">{{ p.libelle }}</option> }
      </select>
    </div>
    @if (affichee() === 'PERSONNALISEE') {
      <div class="dates-periode" [class.invalides]="!!du() && !!au() && du()! > au()!">
        <span>Du</span>
        <input type="date" [max]="au() || null" [ngModel]="du()" (ngModelChange)="changerDate('du', $event)"
               [disabled]="desactive()" aria-label="Date de debut" />
        <span>au</span>
        <input type="date" [min]="du() || null" [ngModel]="au()" (ngModelChange)="changerDate('au', $event)"
               [disabled]="desactive()" aria-label="Date de fin" />
      </div>
    }
  `,
  styles: [`
    :host { display: inline-flex; flex-wrap: wrap; align-items: center; gap: 0.6rem; }
    .choix-periode { flex: 0 0 200px; font-weight: 600; }
    .choix-periode select { width: 100%; }
  `]
})
export class FiltrePeriode {
  readonly du = model<string | null | undefined>(null);
  readonly au = model<string | null | undefined>(null);
  readonly desactive = input(false);
  readonly libelle = input('Periode');
  /** Periodes proposees (toutes par defaut) ; « Entre deux dates » est toujours offert. */
  readonly sans = input<Periode[]>([]);
  /** Une periode a ete choisie ou une date changee : l'ecran recharge. */
  readonly choisi = output<void>();

  readonly periodes = computed(() => PERIODES.filter((p) => p.valeur === 'PERSONNALISEE' || !this.sans().includes(p.valeur)));
  /** « Entre deux dates » choisi a la main : les dates restent visibles meme si elles collent a une periode. */
  private readonly libre = signal(false);
  /**
   * Periode d'ouverture de l'ecran (« Ce mois » partout dans Nova) : plusieurs periodes
   * peuvent avoir les memes dates (le 1er du mois, « Ce mois » = « Aujourd'hui »).
   */
  readonly initiale = input<Periode>('CE_MOIS');
  /** Derniere periode choisie, avec ses dates : elle reste affichee tant que les dates n'ont pas change. */
  private readonly choisie = signal<{ periode: Periode; du: string; au: string } | null>(null);
  readonly affichee = computed<Periode>(() => {
    if (this.libre()) {
      return 'PERSONNALISEE';
    }
    const c = this.choisie() ?? { periode: this.initiale(), ...datesDePeriode(this.initiale()) };
    if (c.du === this.du() && c.au === this.au()) {
      return c.periode;
    }
    return periodeDesDates(this.du(), this.au());
  });

  choisir(periode: Periode): void {
    if (periode === 'PERSONNALISEE') {
      this.libre.set(true);
      return;
    }
    this.libre.set(false);
    const { du, au } = datesDePeriode(periode);
    this.choisie.set({ periode, du, au });
    this.du.set(du);
    this.au.set(au);
    this.choisi.emit();
  }

  changerDate(borne: 'du' | 'au', valeur: string): void {
    this.libre.set(true);
    (borne === 'du' ? this.du : this.au).set(valeur || null);
    const du = this.du();
    const au = this.au();
    if (!du || !au || du <= au) {
      this.choisi.emit();
    }
  }
}
