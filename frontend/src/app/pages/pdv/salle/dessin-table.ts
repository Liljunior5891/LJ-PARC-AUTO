import { Component, computed, input } from '@angular/core';
import { FormeTable } from '../../../core/models/restauration';

/** Chaise vue de dessus : milieu du bord du plateau, dossier tourne vers l'exterieur. */
export interface Chaise {
  x: number;
  y: number;
  angle: number;
  largeur: number;
}

/** Retrait du plateau dans l'emprise de la table, en unites du plan : les chaises occupent ce bord. */
const RETRAIT = 0.8;
const LARGEUR_CHAISE = 3;

/** Une chaise par place, reparties autour du plateau. */
export function placerChaises(forme: FormeTable, largeur: number, hauteur: number, places: number): Chaise[] {
  const l = largeur - 2 * RETRAIT;
  const h = hauteur - 2 * RETRAIT;
  if (forme === 'RONDE') {
    const taille = Math.min(LARGEUR_CHAISE, ((Math.PI * Math.min(l, h)) / places) * 0.75);
    return Array.from({ length: places }, (_, i) => {
      const a = (2 * Math.PI * i) / places - Math.PI / 2;
      return {
        x: largeur / 2 + (l / 2) * Math.cos(a),
        y: hauteur / 2 + (h / 2) * Math.sin(a),
        angle: (Math.atan2(Math.sin(a) / h, Math.cos(a) / l) * 180) / Math.PI + 90,
        largeur: taille
      };
    });
  }
  // Haut, bas, gauche, droite : chaque chaise va au cote le plus degage, les grands cotes d'abord.
  const cotes = [0, 180, 270, 90].map((angle) => {
    const longueur = angle % 180 === 0 ? l : h;
    return { angle, longueur, poids: longueur < Math.max(l, h) ? longueur * 0.7 : longueur, nombre: 0 };
  });
  for (let i = 0; i < places; i++) {
    cotes.reduce((a, b) => (b.poids / (b.nombre + 1) > a.poids / (a.nombre + 1) ? b : a)).nombre++;
  }
  // Une chaise de chaque cote a tour de role : les premiers assis se font face.
  return cotes.flatMap(({ angle, longueur, nombre }) =>
    Array.from({ length: nombre }, (_, i) => {
      const d = RETRAIT + (longueur * (i + 0.5)) / nombre;
      return {
        x: angle === 270 ? RETRAIT : angle === 90 ? largeur - RETRAIT : d,
        y: angle === 0 ? RETRAIT : angle === 180 ? hauteur - RETRAIT : d,
        angle,
        rang: i,
        largeur: Math.min(LARGEUR_CHAISE, (longueur / nombre) * 0.8)
      };
    })
  ).sort((a, b) => a.rang - b.rang);
}

/**
 * Table et chaises vues de dessus. Les couleurs viennent de la page :
 * --plateau, --teinte (contour), --chaise et --chaise-prise.
 */
@Component({
  selector: 'app-dessin-table',
  template: `
    <svg [attr.viewBox]="'0 0 ' + largeur() + ' ' + hauteur()" aria-hidden="true">
      @for (c of chaises(); track $index) {
        <g [class.prise]="$index < occupees()" [attr.transform]="'translate(' + c.x + ' ' + c.y + ') rotate(' + c.angle + ')'">
          <rect class="assise" [attr.x]="-c.largeur * 0.44" y="-1.5" [attr.width]="c.largeur * 0.88" height="2.3" rx="0.5" />
          <rect class="dossier" [attr.x]="-c.largeur / 2" y="-1.8" [attr.width]="c.largeur" height="0.7" rx="0.35" />
        </g>
      }
      <rect class="plateau" x="0.8" y="0.8" [attr.width]="largeur() - 1.6" [attr.height]="hauteur() - 1.6"
            [attr.rx]="forme() === 'RONDE' ? largeur() / 2 : 0.9" [attr.ry]="forme() === 'RONDE' ? hauteur() / 2 : 0.9" />
    </svg>
  `,
  styles: `
    :host { display: block; pointer-events: none; }
    svg { display: block; width: 100%; height: 100%; overflow: visible; }
    .assise { fill: color-mix(in srgb, var(--chaise) 65%, #fff); }
    .dossier { fill: var(--chaise); }
    .prise { --chaise: var(--chaise-prise); }
    .plateau {
      fill: var(--plateau);
      stroke: var(--teinte);
      stroke-width: 0.3;
      stroke-dasharray: var(--pointille, none);
      filter: drop-shadow(0 0.2px 0.3px rgb(16 24 40 / 0.35));
    }
  `
})
export class DessinTable {
  readonly forme = input.required<FormeTable>();
  readonly largeur = input.required<number>();
  readonly hauteur = input.required<number>();
  readonly places = input.required<number>();
  /** Personnes assises : autant de chaises prennent la couleur de la table. */
  readonly occupees = input(0);
  readonly chaises = computed(() => placerChaises(this.forme(), this.largeur(), this.hauteur(), this.places()));
}
