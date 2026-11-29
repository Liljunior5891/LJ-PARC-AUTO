import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { OptionsPdvService } from '../../../core/services/options-pdv.service';
import { Onglet, OngletsInclines } from '../../../shared/onglets-inclines';
import { ApportsPdv } from '../apports/apports';
import { FondsReservePdv } from '../fonds-reserve/fonds-reserve';

type IdOnglet = 'apports' | 'reserve';

/**
 * Argent hors ventes, en un seul ecran : les apports des associes (administrateur)
 * et le fonds de reserve (option des reglages). Chaque onglet garde ses propres regles.
 */
@Component({
  selector: 'app-fonds-pdv',
  imports: [OngletsInclines, ApportsPdv, FondsReservePdv],
  template: `
    @if (onglets().length > 1) {
      <app-onglets-inclines [onglets]="onglets()" [actif]="actif()" (choisir)="choisir($event)" />
    }
    @switch (actif()) {
      @case ('apports') { <app-apports-pdv /> }
      @case ('reserve') { <app-fonds-reserve-pdv /> }
      @default {
        <div class="message info">Aucun fonds a afficher : le fonds de reserve s'active dans les reglages du point de vente.</div>
      }
    }
  `
})
export class FondsPdv {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly options = inject(OptionsPdvService);
  private readonly estAdmin = inject(AuthService).aRole('ADMIN');

  private readonly demande = toSignal(this.route.queryParamMap.pipe(map((p) => p.get('onglet'))));

  readonly onglets = computed<Onglet[]>(() => [
    ...(this.estAdmin ? [{ id: 'apports', libelle: 'Apports de fonds' }] : []),
    ...(this.options.fondsReserveActif() ? [{ id: 'reserve', libelle: 'Fonds de reserve' }] : [])
  ]);

  /** Onglet demande dans l'adresse s'il est permis, sinon le premier. */
  readonly actif = computed<IdOnglet | null>(() => {
    const ids = this.onglets().map((o) => o.id);
    const demande = this.demande();
    return (demande && ids.includes(demande) ? demande : ids[0] ?? null) as IdOnglet | null;
  });

  choisir(id: string): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: id }, replaceUrl: true });
  }
}
