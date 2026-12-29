import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { AuthService } from '../core/auth/auth.service';
import { AffichageCaisseService, ecranDeCaisse } from '../core/services/affichage-caisse.service';
import { PageAffichee } from './page-affichee';

/** Plein ecran du navigateur : au bouton, et de lui-meme sur les caisses et les postes. */
@Injectable()
export class PleinEcran {
  private readonly auth = inject(AuthService);
  private readonly affichageCaisse = inject(AffichageCaisseService);
  private readonly page = inject(PageAffichee);

  readonly pleinEcran = signal(false);

  constructor() {
    const destroyRef = inject(DestroyRef);
    const suivrePleinEcran = () => {
      this.pleinEcran.set(!!document.fullscreenElement);
      if (!document.fullscreenElement) {
        // Quitte par Echap ou le bouton : plus impose jusqu'a la prochaine connexion.
        this.affichageCaisse.noterPleinEcranQuitte();
      }
    };
    document.addEventListener('fullscreenchange', suivrePleinEcran);
    // Caisse et postes de travail en plein ecran par defaut : le navigateur ne l'accorde
    // que sur un geste, il est donc pris au premier clic ou a la premiere touche.
    const gestePleinEcran = (e: Event) => {
      if (e instanceof KeyboardEvent && (e.key === 'Escape' || e.key === 'F11')) {
        return;
      }
      if (this.auth.estPoste() || ecranDeCaisse(this.page.url())) {
        this.affichageCaisse.entrerPleinEcran();
      }
    };
    document.addEventListener('click', gestePleinEcran, true);
    document.addEventListener('keydown', gestePleinEcran, true);
    destroyRef.onDestroy(() => {
      document.removeEventListener('fullscreenchange', suivrePleinEcran);
      document.removeEventListener('click', gestePleinEcran, true);
      document.removeEventListener('keydown', gestePleinEcran, true);
    });
  }

  /** Plein ecran du navigateur : il ne s'obtient que d'un geste de l'utilisateur. */
  basculerPleinEcran(): void {
    if (document.fullscreenElement) {
      void document.exitFullscreen();
    } else {
      this.affichageCaisse.reprendrePleinEcran();
      void document.documentElement.requestFullscreen?.().catch(() => undefined);
    }
  }
}
