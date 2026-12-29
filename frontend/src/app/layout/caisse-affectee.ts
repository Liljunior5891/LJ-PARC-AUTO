import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { AuthService } from '../core/auth/auth.service';
import { PdvService } from '../core/services/pdv.service';

/** La caisse du caissier : sans caisse affectee, il attend que le gerant lui en donne une. */
@Injectable()
export class CaisseAffectee {
  private readonly auth = inject(AuthService);
  private readonly pdv = inject(PdvService);

  /** Poste de caisse sans caisse affectee : un ecran plein remplace celui de la caisse. */
  private readonly posteCaissier = this.auth.estPoste() && this.auth.aRole('CAISSIER');
  readonly sansCaisse = signal(false);
  readonly verificationCaisse = signal(false);

  verifierCaisse(): void {
    if (!this.posteCaissier || this.verificationCaisse()) {
      return;
    }
    this.verificationCaisse.set(true);
    this.pdv.caissesDisponibles().subscribe({
      next: (caisses) => {
        this.verificationCaisse.set(false);
        this.sansCaisse.set(caisses.length === 0);
      },
      error: () => this.verificationCaisse.set(false)
    });
  }

  constructor() {
    if (this.posteCaissier) {
      this.verifierCaisse();
      // Le gerant peut affecter la caisse pendant que le caissier attend devant l'ecran.
      const relecture = window.setInterval(() => this.sansCaisse() && this.verifierCaisse(), 20_000);
      inject(DestroyRef).onDestroy(() => clearInterval(relecture));
    }
  }
}
