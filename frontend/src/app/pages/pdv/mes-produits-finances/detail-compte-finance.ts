import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { LIBELLES_MOUVEMENT, MonCompteFinance } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { IconeTrait } from '../../../shared/icone-trait';
import { datesDePeriode } from '../../../shared/periodes';

/**
 * Detail d'un compte finance, pour l'associe : ses produits sur la periode
 * (ventes, cout, marge, stock), les produits du compte et le releve. Ouvert
 * depuis « Mon compte > Mes produits finances ».
 */
@Component({
  selector: 'app-detail-compte-finance',
  imports: [DatePipe, DecimalPipe, FiltrePeriode, IconeTrait, RouterLink],
  templateUrl: './detail-compte-finance.html',
  styleUrl: './detail-compte-finance.scss'
})
export class DetailCompteFinance implements OnInit {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly libelles = LIBELLES_MOUVEMENT;
  readonly filtre = { ...datesDePeriode('CE_MOIS') };
  readonly compte = signal<MonCompteFinance | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  private id = 0;

  readonly totaux = computed(() => (this.compte()?.produits ?? []).reduce((t, p) => ({
    ventes: t.ventes + p.ventes, cout: t.cout + p.coutVentes, marge: t.marge + p.marge, pertes: t.pertes + p.pertes,
    stock: t.stock + p.valeurStock
  }), { ventes: 0, cout: 0, marge: 0, pertes: 0, stock: 0 }));
  readonly tauxMarge = computed(() => {
    const t = this.totaux();
    return t.ventes ? Math.round((t.marge / t.ventes) * 1000) / 10 : 0;
  });
  /** Produit qui fait le plus de marge : sert d'echelle aux barres du tableau. */
  readonly margeMax = computed(() => Math.max(1, ...(this.compte()?.produits ?? []).map((p) => p.marge)));

  ngOnInit(): void {
    this.id = Number(this.route.snapshot.paramMap.get('id'));
    const q = this.route.snapshot.queryParamMap;
    if (q.get('du') && q.get('au')) {
      this.filtre.du = q.get('du')!;
      this.filtre.au = q.get('au')!;
    }
    this.charger();
  }

  charger(): void {
    if (!this.filtre.du || !this.filtre.au) {
      return;
    }
    const debut = new Date(`${this.filtre.du}T00:00:00`);
    const fin = new Date(`${this.filtre.au}T00:00:00`);
    fin.setDate(fin.getDate() + 1);
    // La periode va dans l'adresse : elle suit entre la liste et le detail, et au retour.
    void this.router.navigate([], { relativeTo: this.route, queryParams: { du: this.filtre.du, au: this.filtre.au },
      queryParamsHandling: 'merge', replaceUrl: true });
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.mesComptes(debut.toISOString(), fin.toISOString()).subscribe({
      next: (liste) => {
        this.chargement.set(false);
        const c = liste.find((x) => x.compte.id === this.id) ?? null;
        this.compte.set(c);
        if (!c) {
          this.erreur.set("Ce compte n'est pas parmi ceux que vous financez.");
        }
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement impossible.');
      }
    });
  }

  part(marge: number): number {
    return marge > 0 ? Math.round((marge / this.margeMax()) * 100) : 0;
  }
}
