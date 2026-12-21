import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { CodeModule } from '../../core/models/models';
import { FONCTIONNALITES_VARIANTES, ICONES_VARIANTES, ModuleCatalogue, PRESENTATION_MODULES } from '../../core/models/plateforme';
import { PlateformeService } from '../../core/services/plateforme.service';
import { Modale } from '../../shared/modale';
import { DIAPOSITIVES } from '../../shared/fond-modules';
import { SceneModule } from '../../shared/scene-module';

/**
 * Catalogue des modules de la plateforme et etat de souscription de l'entreprise.
 *
 * Tout compte voit ce qui est active ; seul l'administrateur active ou
 * desactive. Un module qui se decline (le point de vente d'une boutique ou
 * d'un restaurant) demande son type d'activite a l'activation, modifiable
 * ensuite. La session est mise a jour aussitot : le menu suit sans
 * reconnexion.
 */
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { InstallationPriveeService, LicenceInstallation } from '../../core/services/installation-privee.service';
@Component({
  selector: 'app-modules',
  imports: [FormsModule, Modale, DatePipe, SceneModule, NgTemplateOutlet],
  templateUrl: './modules.html',
  styleUrl: './modules.scss'
})
export class Modules implements OnInit {
  private readonly service = inject(PlateformeService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly installationPrivee = inject(InstallationPriveeService);
  /** Installation chez le client : sa licence, en tete de page. */
  readonly licence = signal<LicenceInstallation | null>(null);

  readonly presentation = PRESENTATION_MODULES;
  readonly icones = ICONES_VARIANTES;
  readonly fonctionnalitesVariantes = FONCTIONNALITES_VARIANTES;
  readonly estAdmin = this.auth.estAdmin();
  readonly entreprise = this.auth.utilisateur()?.entrepriseNom;

  readonly modules = signal<ModuleCatalogue[]>([]);
  readonly chargement = signal(true);
  readonly enCours = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);

  /** Module dont on choisit le type d'activite, a l'activation ou pour en changer. */
  readonly choix = signal<{ module: ModuleCatalogue; activation: boolean } | null>(null);
  readonly varianteChoisie = signal<string | null>(null);
  /** Module dont on consulte le detail des fonctionnalites. */
  readonly detail = signal<ModuleCatalogue | null>(null);

  ngOnInit(): void {
    this.installationPrivee.privee$.subscribe((privee) => {
      if (privee && this.estAdmin) {
        this.installationPrivee.licence().subscribe({ next: (l) => this.licence.set(l), error: () => undefined });
      }
    });
    this.service.modules().subscribe({
      next: (modules) => this.appliquer(modules),
      error: () => {
        this.chargement.set(false);
        this.erreur.set('Chargement des modules impossible.');
      }
    });
  }

  readonly actifs = computed(() => this.modules().filter((m) => m.actif));
  readonly autres = computed(() => this.modules().filter((m) => !m.actif));

  /** Couleurs, accroche et points forts du module, repris de la page de connexion. */
  habillage(code: CodeModule): { accroche: string; points: string[]; degrade: string; accent: string; scene: boolean } {
    const d = DIAPOSITIVES.find((x) => x.code === code);
    return d
      ? { ...d, scene: true }
      : { accroche: '', points: [], degrade: 'linear-gradient(135deg, #1e1b4b 0%, #9d174d 100%)', accent: '#f9a8d4', scene: false };
  }

  aucunActif(): boolean {
    return !this.chargement() && this.modules().every((m) => !m.actif);
  }

  libelleVariante(module: ModuleCatalogue): string | null {
    return module.variantes.find((v) => v.code === module.variante)?.libelle ?? null;
  }

  ouvrir(module: ModuleCatalogue): void {
    void this.router.navigateByUrl(this.auth.accueilModule(module.code));
  }

  activer(module: ModuleCatalogue): void {
    if (module.variantes.length > 0) {
      this.demanderVariante(module, true);
      return;
    }
    this.executer(module, this.service.activer(module.code));
  }

  demanderVariante(module: ModuleCatalogue, activation: boolean): void {
    this.erreur.set(null);
    this.detail.set(null);
    this.varianteChoisie.set(module.variante ?? null);
    this.choix.set({ module, activation });
  }

  confirmerVariante(): void {
    const choix = this.choix();
    const variante = this.varianteChoisie();
    if (!choix || !variante) {
      return;
    }
    const { module, activation } = choix;
    const appel = activation
      ? this.service.activer(module.code, variante)
      : this.service.changerVariante(module.code, variante);
    this.executer(module, appel, () => this.choix.set(null));
  }

  desactiver(module: ModuleCatalogue): void {
    this.executer(module, this.service.desactiver(module.code));
  }

  private executer(
    module: ModuleCatalogue,
    appel: ReturnType<PlateformeService['activer']>,
    ensuite?: () => void
  ): void {
    if (this.enCours()) {
      return;
    }
    this.enCours.set(module.code);
    this.erreur.set(null);
    appel.subscribe({
      next: (modules) => {
        this.enCours.set(null);
        this.appliquer(modules);
        ensuite?.();
      },
      error: (reponse) => {
        this.enCours.set(null);
        const message = (reponse as { error?: { message?: string } })?.error?.message;
        this.erreur.set(message ?? 'Operation impossible.');
      }
    });
  }

  private appliquer(modules: ModuleCatalogue[]): void {
    this.chargement.set(false);
    this.modules.set(modules);
    const actifs = modules.filter((m) => m.actif);
    const variantes: Partial<Record<CodeModule, string>> = {};
    for (const m of actifs) {
      if (m.variante) {
        variantes[m.code] = m.variante;
      }
    }
    this.auth.mettreAJourModules(actifs.map((m) => m.code), variantes);
  }
}
