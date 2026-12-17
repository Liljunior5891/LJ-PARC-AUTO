import { Component, computed, inject } from '@angular/core';
import { EtatPlateformeService } from '../../core/services/etat-plateforme.service';
import { DECORS } from './decors';

/** Motifs et souhait de la fete en cours ; rien hors periode. */
@Component({
  selector: 'app-motifs-fete',
  template: `
    @if (fete(); as f) {
      <span class="motifs" aria-hidden="true">
        @for (m of f.motifs; track m) { <img [src]="'/fetes/' + m + '.svg'" alt="" /> }
      </span>
      <strong>{{ f.souhait }}</strong>
    }
  `,
  styles: `
    :host { display: flex; align-items: center; gap: .6rem; min-width: 0; font-size: .9rem; }
    :host:empty { display: none; }
    .motifs { display: inline-flex; flex: none; gap: .35rem; }
    img { display: block; width: auto; height: var(--taille-motif, 26px); }
    strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    @media print { :host { display: none; } }
  `
})
export class MotifsFete {
  private readonly etat = inject(EtatPlateformeService);
  readonly fete = computed(() => {
    const f = this.etat.feteAffichee();
    return f ? { souhait: f.souhait, motifs: DECORS[f.code].motifs } : null;
  });
}
