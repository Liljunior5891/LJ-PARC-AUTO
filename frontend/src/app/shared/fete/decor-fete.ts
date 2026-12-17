import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter, map } from 'rxjs';
import { EtatPlateformeService } from '../../core/services/etat-plateforme.service';
import { DECORS } from './decors';

/** Pages d'entree, ou des motifs tombent doucement ; ailleurs, la guirlande seule ne gene pas le travail. */
const PAGES_ANIMEES = ['/', '/connexion', '/inscription'];

/** Decor commun a toutes les pages pendant une fete : guirlande en haut de l'ecran. Ne capte aucun clic. */
@Component({
  selector: 'app-decor-fete',
  // Classe lue par styles.scss : bonnet sur le logo Nova.
  host: { '[class.noel]': "code() === 'NOEL'" },
  template: `
    @if (decor(); as d) {
      <svg class="guirlande" width="100%" height="16" aria-hidden="true">
        <defs>
          <pattern id="motif-guirlande" width="112" height="16" patternUnits="userSpaceOnUse">
            <path d="M0 1 Q28 9 56 1 T112 1" fill="none" stroke="#5f6b66" stroke-width="1.2" />
            @for (c of d.couleurs; track $index) {
              <ellipse [attr.cx]="14 + $index * 28" [attr.cy]="$index % 2 ? 7 : 9" rx="3" ry="4.4" [attr.fill]="c" />
            }
          </pattern>
        </defs>
        <rect width="100%" height="16" fill="url(#motif-guirlande)" />
      </svg>
      @if (anime()) {
        <div class="chute" aria-hidden="true">
          @for (p of flocons; track $index) {
            <img [src]="'/fetes/' + d.chute + '.svg'" alt="" [style.left.%]="p.x" [style.width.px]="p.taille"
                 [style.animation-duration.s]="p.duree" [style.animation-delay.s]="-p.retard" />
          }
        </div>
      }
    }
  `,
  styles: `
    .guirlande { position: fixed; top: 0; left: 0; z-index: 110; display: block; pointer-events: none; }
    .chute { position: fixed; inset: 0; z-index: 1; overflow: hidden; pointer-events: none; }
    .chute img { position: absolute; top: -40px; opacity: .55; animation: tomber linear infinite; }
    @keyframes tomber {
      from { transform: translate3d(0, 0, 0) rotate(0); }
      50% { transform: translate3d(24px, 55vh, 0) rotate(140deg); }
      to { transform: translate3d(-8px, 110vh, 0) rotate(280deg); }
    }
    @media (prefers-reduced-motion: reduce) { .chute { display: none; } }
    @media print { :host { display: none; } }
  `
})
export class DecorFete {
  private readonly etat = inject(EtatPlateformeService);
  private readonly router = inject(Router);

  readonly code = computed(() => this.etat.feteAffichee()?.code);
  readonly decor = computed(() => {
    const code = this.code();
    return code ? DECORS[code] : null;
  });

  private readonly url = toSignal(this.router.events.pipe(
    filter((e) => e instanceof NavigationEnd), map((e) => e.urlAfterRedirects.split(/[?#]/)[0])));
  readonly anime = computed(() => PAGES_ANIMEES.includes(this.url() ?? ''));

  readonly flocons = Array.from({ length: 16 }, (_, i) => ({
    x: (i * 37 + 5) % 100, taille: 14 + (i * 7) % 14, duree: 14 + (i * 5) % 12, retard: (i * 11) % 26
  }));
}
