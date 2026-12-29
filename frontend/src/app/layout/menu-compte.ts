import { Injectable, effect, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth/auth.service';
import { InstallationService } from '../core/services/installation.service';

/** Menu du nom et de l'avatar, et panneau « Mon compte ». */
@Injectable()
export class MenuCompte {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  constructor() {
    // Mot de passe provisoire : « Mon compte » s'ouvre tant qu'il n'est pas change.
    effect(() => {
      if (this.auth.utilisateur()?.motDePasseAChanger || this.auth.utilisateur()?.deuxFacteursAActiver) {
        this.compteOuvert.set(true);
      }
    });
  }

  /** Menu du compte, ouvert par le nom ou l'avatar : « Mon compte » et deconnexion. */
  readonly menuCompte = signal(false);
  readonly installation = inject(InstallationService);

  installer(): void {
    this.menuCompte.set(false);
    void this.installation.installer();
  }
  readonly compteOuvert = signal(false);

  basculerMenuCompte(): void {
    this.menuCompte.update((ouvert) => !ouvert);
  }

  ouvrirMesBulletins(): void {
    this.menuCompte.set(false);
    void this.router.navigate(['/mes-bulletins']);
  }

  ouvrirGuide(): void {
    this.menuCompte.set(false);
    void this.router.navigate(['/guide']);
  }

  ouvrirCompte(): void {
    this.menuCompte.set(false);
    this.compteOuvert.set(true);
  }

  /** Un clic ailleurs referme le menu. */
  fermerSiAilleurs(cible: HTMLElement | null): void {
    if (this.menuCompte() && !cible?.closest?.('.zone-compte')) {
      this.menuCompte.set(false);
    }
  }
}
