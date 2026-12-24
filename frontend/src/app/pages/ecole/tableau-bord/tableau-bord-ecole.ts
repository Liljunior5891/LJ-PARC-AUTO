import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { Component, LOCALE_ID, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TableauBordEcole } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { IconeTrait } from '../../../shared/icone-trait';
import { grosMontant } from '../../../shared/montant';
import { PERIODES, datesDePeriode, periodeDesDates } from '../../../shared/periodes';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

const LARGEUR = 820;
const HAUTEUR = 260;
const MARGE_GAUCHE = 44;

/** Tableau de bord de la direction, sur le modele de ceux du parc, du point de vente et de l'hotel. */
@Component({
  selector: 'app-tableau-bord-ecole',
  imports: [DecimalPipe, DatePipe, NgTemplateOutlet, RouterLink, FiltrePeriode, IconeTrait, ChoixEcole],
  templateUrl: './tableau-bord-ecole.html',
  styleUrls: ['../../tableau-bord/tableau-bord.scss', '../../pdv/tableau-bord/tableau-bord-pdv.scss', './tableau-bord-ecole.scss']
})
export class TableauBordEcolePage {
  private readonly service = inject(EcoleService);
  private readonly locale = inject(LOCALE_ID);
  readonly ctx = inject(ContexteEcole);
  readonly largeur = LARGEUR;
  readonly hauteur = HAUTEUR;

  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  readonly donnees = signal<TableauBordEcole | null>(null);
  readonly chargement = signal(true);
  readonly erreur = signal<string | null>(null);
  readonly libellePeriode = signal('');
  private demande = 0;

  readonly periode = computed(() => this.ctx.periodes().find((p) => p.id === this.ctx.periodeId())?.libelle ?? '—');
  readonly maximumAbsences = computed(() => Math.max(...(this.donnees()?.parJour ?? []).map((p) => p.absences), 1));
  readonly pasEtiquettes = computed(() => Math.max(1, Math.ceil((this.donnees()?.parJour.length ?? 0) / 16)));

  readonly courbe = computed(() => {
    const serie = this.donnees()?.parJour ?? [];
    const haut = Math.max(...serie.map((p) => p.encaisse), 1);
    const utile = LARGEUR - MARGE_GAUCHE - 16;
    const y = (v: number) => 10 + ((haut - v) / haut) * (HAUTEUR - 30);
    const points = serie.map((p, i) => ({ ...p, x: MARGE_GAUCHE + (serie.length < 2 ? utile / 2 : (i * utile) / (serie.length - 1)), y: y(p.encaisse) }));
    const pas = Math.max(1, Math.ceil(serie.length / 12));
    return {
      points, trace: points.map((p) => `${p.x},${p.y}`).join(' '),
      graduations: [0, 1, 2, 3, 4].map((n) => haut - (haut * n) / 4).map((valeur) => ({ valeur, y: y(valeur) })),
      etiquettes: points.filter((_, i) => i % pas === 0)
    };
  });

  charger(): void {
    const annee = this.ctx.anneeId();
    const demande = ++this.demande;
    if (!annee || !this.du || !this.au || this.du > this.au) {
      this.chargement.set(false);
      if (!annee) {
        this.donnees.set(null);
      }
      return;
    }
    this.chargement.set(!this.donnees());
    const { du, au } = this;
    this.service.tableauBord(annee, this.ctx.periodeId(), du, au).subscribe({
      next: (d) => {
        if (demande === this.demande) {
          this.donnees.set(d);
          this.chargement.set(false);
          this.erreur.set(null);
          this.libellePeriode.set(this.nommer(du, au));
        }
      },
      error: (e) => {
        if (demande === this.demande) {
          this.chargement.set(false);
          this.erreur.set(e?.error?.message ?? "Impossible de charger les indicateurs de l'école.");
        }
      }
    });
  }

  private nommer(du: string, au: string): string {
    const p = periodeDesDates(du, au);
    const date = (iso: string) => iso.split('-').reverse().join('/');
    return p === 'PERSONNALISEE' ? `du ${date(du)} au ${date(au)}` : PERIODES.find((x) => x.valeur === p)!.libelle;
  }

  grosMontant(valeur: number): string {
    return grosMontant(valeur, this.locale);
  }

  part(valeur: number, maximum: number): number {
    return valeur <= 0 || maximum <= 0 ? 0 : Math.max(1, Math.round((valeur / maximum) * 100));
  }

  abrege(valeur: number): string {
    return valeur >= 1_000_000 ? `${(valeur / 1_000_000).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} M`
      : valeur >= 1000 ? `${Math.round(valeur / 1000)} k` : String(Math.round(valeur));
  }

  initiales(nom: string): string {
    return nom.split(/\s+/).filter(Boolean).slice(0, 2).map((m) => m[0].toUpperCase()).join('');
  }
}
