import { Injectable, computed, inject } from '@angular/core';
import { AuthService } from '../core/auth/auth.service';
import { InstallationPriveeService } from '../core/services/installation-privee.service';
import { LieuxService } from '../core/services/lieux.service';
import { OptionsPdvService } from '../core/services/options-pdv.service';
import { EntreeMenu, MENU, MENU_PLATEFORME, Onglet } from './entrees-menu';

/** Ce que le profil connecte a le droit d'ouvrir dans le menu. */
@Injectable()
export class OngletsAutorises {
  private readonly auth = inject(AuthService);
  private readonly lieux = inject(LieuxService);
  private readonly optionsPdv = inject(OptionsPdvService);
  private readonly installationPrivee = inject(InstallationPriveeService);

  /**
   * Onglets reduits aux modules actives et aux entrees que le profil a le droit
   * d'ouvrir. Calcules a partir de la session, ils suivent une activation de module.
   */
  readonly onglets = computed<Onglet[]>(() => {
    this.auth.utilisateur();
    if (this.auth.estSuperAdmin()) {
      return MENU_PLATEFORME;
    }
    const lieuxActifs = this.lieux.actif();
    const optionsActives = { associes: this.optionsPdv.associesActif(), circuit: this.optionsPdv.circuitActif(),
      // Les depenses du gerant payees par le fonds de reserve passent aussi par l'ecran des validations.
      validation: this.optionsPdv.validationDepensesActive() || this.optionsPdv.fondsReserveActif(),
      reserve: this.optionsPdv.fondsReserveActif() };
    // Variantes du point de vente et de l'ecole : leurs codes ne se recoupent pas.
    const variantes = [this.auth.variante('POINT_DE_VENTE') ?? '', this.auth.variante('ECOLE') ?? 'ECOLE'];
    const privee = this.installationPrivee.privee();
    const autorise = (e: Omit<EntreeMenu, 'libelle'>) =>
      (!e.serviceEnLigne || !privee) &&
      (!e.avecLieux || lieuxActifs) &&
      (!e.option || optionsActives[e.option]) &&
      (!e.roles || this.auth.aRole(...e.roles)) &&
      (!e.sansRoles || !this.auth.aRole(...e.sansRoles)) &&
      (!e.sansModules || !e.sansModules.some((m) => this.auth.aModule(m))) &&
      (!e.avecModules || e.avecModules.every((m) => this.auth.aModule(m))) &&
      (!e.avecUnDesModules || e.avecUnDesModules.some((m) => this.auth.aModule(m))) &&
      (!e.module || this.auth.peutUtiliser(e.module)) &&
      (!e.variante || variantes.some((v) => (Array.isArray(e.variante) ? e.variante.includes(v) : e.variante === v)));
    const filtrer = (entrees: EntreeMenu[]): EntreeMenu[] =>
      entrees
        .filter(autorise)
        .map((e) => (e.enfants ? { ...e, enfants: e.enfants.filter(autorise) } : e))
        .filter((e) => !e.enfants || e.enfants.length > 0);
    return MENU
      .filter(autorise)
      .map((onglet) => ({ ...onglet, entrees: filtrer(onglet.entrees) }))
      .filter((onglet) => onglet.entrees.length > 0);
  });
}
