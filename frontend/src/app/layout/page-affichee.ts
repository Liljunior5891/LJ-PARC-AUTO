import { Injectable, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService } from '../core/auth/auth.service';
import { AffichageCaisseService } from '../core/services/affichage-caisse.service';

/** La page ouverte, et la barre qui va avec : grand menu ou barre fine d'un poste de travail. */
@Injectable()
export class PageAffichee {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly affichageCaisse = inject(AffichageCaisseService);

  readonly url = toSignal(
    this.router.events.pipe(
      filter((evenement) => evenement instanceof NavigationEnd),
      map((evenement) => evenement.urlAfterRedirects)
    ),
    { initialValue: this.router.url }
  );

  /** Ecran de caisse de la boutique affiche. */
  readonly surCaisse = computed(() => this.url().split(/[?#]/)[0] === '/pdv/caisse');
  /** Barre fine au lieu du grand menu : toujours pour un poste, sur la caisse en mode caisse pour les autres. */
  readonly barreFine = computed(() => this.auth.estPoste() || (this.surCaisse() && this.affichageCaisse.compacte()));

  /** Intitule de l'ecran du poste, dans la barre fine. */
  readonly ecranPoste = computed(() => {
    const url = this.url();
    if (url.startsWith('/pdv/cuisine')) {
      return 'Ecran de preparation';
    }
    if (url.startsWith('/pdv/salle')) {
      return 'Plan de salle';
    }
    if (url.startsWith('/pdv/commandes')) {
      return 'Commande';
    }
    return 'Caisse';
  });

  correspond(route: string | undefined): boolean {
    const url = this.url();
    return !!route && (url === route || url.startsWith(route + '/') || url.startsWith(route + '?'));
  }
}
