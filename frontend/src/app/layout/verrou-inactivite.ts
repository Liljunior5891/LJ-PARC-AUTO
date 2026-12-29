import { DestroyRef, Injectable, effect, inject } from '@angular/core';
import { AuthService } from '../core/auth/auth.service';
import { OptionsPdvService } from '../core/services/options-pdv.service';
import { ReglagesAgencesService } from '../core/services/reglages-agences.service';
import { VerrouService } from '../core/services/verrou.service';

/** Qui a un ecran a verrouiller, et son verrouillage apres quelques minutes sans geste. */
@Injectable()
export class VerrouInactivite {
  private readonly auth = inject(AuthService);
  private readonly optionsPdv = inject(OptionsPdvService);
  private readonly verrou = inject(VerrouService);

  /** Le caissier et le serveur levent le verrou de leur ecran avec leur code PIN. */
  readonly avecVerrou = this.auth.estPoste() && this.auth.aRole('CAISSIER', 'SERVEUR');
  /** Le caissier d'agence aussi : verrou apres quelques minutes sans geste, leve par son code PIN. */
  readonly verrouAgence = !this.auth.estPoste() && this.auth.peutUtiliser('AGENCES') && this.auth.aRole('CAISSIER_AGENCE')
    && !this.auth.aRole('ADMIN', 'SUPERVISEUR_AGENCE');

  constructor() {
    if (this.avecVerrou || this.verrouAgence) {
      this.lireDelaiVerrou();
      this.surveillerInactivite(inject(DestroyRef));
    }
  }

  /** Delai de verrouillage regle par l'administrateur : reglages des agences pour le caissier d'agence, du point de vente sinon. */
  private lireDelaiVerrou(): void {
    const appliquer = (m?: number | null) => {
      if (m && m > 0) {
        this.verrou.minutes.set(m);
      }
    };
    if (this.verrouAgence) {
      inject(ReglagesAgencesService).reglages().subscribe({ next: (r) => appliquer(r.minutesVerrouCaisse) });
    } else {
      // Les reglages du point de vente sont deja lus au demarrage (options).
      effect(() => appliquer(this.optionsPdv.reglages()?.minutesVerrouCaisse));
    }
  }

  /** Sans geste pendant le delai regle, la caisse se verrouille d'elle-meme. */
  private surveillerInactivite(destroyRef: DestroyRef): void {
    let minuterie = 0;
    const relancer = () => {
      this.verrou.signalerActivite();
      clearTimeout(minuterie);
      minuterie = window.setTimeout(() => this.verrou.verrouiller(), this.verrou.minutes() * 60_000);
    };
    // Un nouveau delai s'applique tout de suite.
    effect(() => {
      this.verrou.minutes();
      relancer();
    });
    const evenements = ['pointerdown', 'keydown', 'touchstart'];
    evenements.forEach((e) => document.addEventListener(e, relancer, { passive: true }));
    relancer();
    destroyRef.onDestroy(() => {
      clearTimeout(minuterie);
      evenements.forEach((e) => document.removeEventListener(e, relancer));
    });
  }
}
