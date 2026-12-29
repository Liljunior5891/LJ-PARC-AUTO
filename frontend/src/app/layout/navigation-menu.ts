import { Injectable, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter } from 'rxjs';
import { EntreeMenu, Onglet } from './entrees-menu';
import { OngletsAutorises } from './onglets-autorises';
import { PageAffichee } from './page-affichee';

/** Le menu deplie : onglet, groupe et panneau ouverts, au clic ou en suivant la page. */
@Injectable()
export class NavigationMenu {
  private readonly router = inject(Router);
  private readonly autorises = inject(OngletsAutorises);
  private readonly page = inject(PageAffichee);

  /** Telephone ou petite tablette : le menu reste replie et se referme apres chaque page choisie. */
  private readonly petitEcran = window.matchMedia('(max-width: 900px)');
  /** Le panneau sous les onglets peut etre replie pour gagner de la hauteur. */
  readonly panneauOuvert = signal(!this.petitEcran.matches);

  constructor() {
    this.router.events
      .pipe(filter((evenement) => evenement instanceof NavigationEnd), takeUntilDestroyed())
      .subscribe(() => {
        this.ongletChoisi.set(null);
        this.groupeChoisi.set(null);
        if (this.petitEcran.matches) {
          this.panneauOuvert.set(false);
        }
      });
  }

  /** Onglet de la page affichee. */
  private readonly ongletDeLaPage = computed(() => {
    this.page.url();
    return this.autorises.onglets().find((onglet) =>
      [
        ...onglet.entrees.flatMap((entree) => [entree.route, ...(entree.enfants ?? []).map((e) => e.route)]),
        ...(onglet.autresRoutes ?? [])
      ].some((route) => this.page.correspond(route))
    ) ?? this.autorises.onglets()[0];
  });

  /** Groupe deplie au clic ; une navigation le remet sur celui de la page. */
  private readonly groupeChoisi = signal<string | null>(null);

  /** Groupe dont les sous-menus s'affichent : celui choisi, sinon celui de la page ouverte. */
  readonly groupeOuvert = computed<EntreeMenu | null>(() => {
    const groupes = (this.ongletOuvert()?.entrees ?? []).filter((e) => e.enfants);
    return groupes.find((g) => g.libelle === this.groupeChoisi())
      ?? groupes.find((g) => this.groupeActif(g))
      ?? null;
  });

  /** Un groupe est actif quand la page ouverte est l'un de ses sous-menus. */
  groupeActif(groupe: EntreeMenu): boolean {
    return (groupe.enfants ?? []).some((e) => this.page.correspond(e.route));
  }

  /**
   * Un groupe dont aucune page n'est ouverte s'ouvre sur son premier sous-menu ;
   * celui de la page en cours se replie ou se deplie seulement.
   */
  basculerGroupe(groupe: EntreeMenu): void {
    const premier = groupe.enfants?.[0]?.route;
    if (premier && !this.groupeActif(groupe)) {
      this.groupeChoisi.set(groupe.libelle);
      void this.router.navigateByUrl(premier);
      return;
    }
    this.groupeChoisi.set(this.groupeOuvert()?.libelle === groupe.libelle ? '' : groupe.libelle);
  }

  /** Onglet choisi au clic ; une navigation le remet sur celui de la page. */
  private readonly ongletChoisi = signal<string | null>(null);

  readonly ongletOuvert = computed(() =>
    this.autorises.onglets().find((onglet) => onglet.id === this.ongletChoisi()) ?? this.ongletDeLaPage()
  );

  /** Un clic ouvre le panneau de l'onglet ; un second clic sur le meme le replie. */
  ouvrirOnglet(onglet: Onglet): void {
    if (onglet.id === this.ongletOuvert().id && this.panneauOuvert()) {
      this.panneauOuvert.set(false);
      return;
    }
    this.ongletChoisi.set(onglet.id);
    this.groupeChoisi.set(null);
    this.panneauOuvert.set(true);
  }

  /** L'onglet de la page reste marque, meme quand on en consulte un autre. */
  estOngletDeLaPage(onglet: Onglet): boolean {
    return onglet.id === this.ongletDeLaPage().id;
  }

  basculerPanneau(): void {
    this.panneauOuvert.update((ouvert) => !ouvert);
  }
}
