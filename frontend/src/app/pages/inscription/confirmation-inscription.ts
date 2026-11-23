import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { PlateformeService } from '../../core/services/plateforme.service';
import { environment } from '../../../environments/environment';

/**
 * Lien envoye par e-mail a l'inscription : confirme l'adresse, cree le compte
 * de l'entreprise et ouvre la session de son administrateur.
 */
@Component({
  selector: 'app-confirmation-inscription',
  imports: [RouterLink],
  template: `
    <div class="page-connexion">
      <div class="fond" aria-hidden="true">
        <span class="lueur jaune"></span><span class="lueur vert"></span>
        <span class="lueur bleu"></span><span class="lueur rouge"></span>
        <span class="grille"></span>
      </div>
      <div class="colonne-formulaire">
        <header class="haut">
          <a routerLink="/" aria-label="Retour à l'accueil">
            <img src="/nova-detoure.png" [alt]="nomPlateforme" width="96" height="36" />
          </a>
        </header>
        <div class="zone-formulaire">
          <section class="carte-connexion" aria-live="polite">
            @if (erreur(); as e) {
              <span class="pastille-etape"><span class="point rouge"></span> Lien d’inscription</span>
              <h1>Confirmation impossible</h1>
              <div class="message erreur">{{ e }}</div>
              <a class="bouton-nova" routerLink="/inscription">Recommencer l’inscription <span aria-hidden="true">→</span></a>
              <a class="bouton-contour" routerLink="/connexion">Se connecter</a>
            } @else {
              <span class="pastille-etape"><span class="point"></span> Lien d’inscription</span>
              <h1>Création de votre compte…</h1>
              <p class="sous-titre">Nous préparons l’espace de votre entreprise. Vous allez être redirigé dans un instant.</p>
              <div class="chargement" aria-hidden="true"><span></span></div>
            }
          </section>
        </div>
      </div>
      <aside class="vitrine" aria-hidden="true">
        <div class="contenu-vitrine">
          <span class="barre-logo"><i></i><i></i><i></i><i></i></span>
          <h2>Bienvenue sur<br /><span class="degrade">{{ nomPlateforme }}.</span></h2>
          <p>Toute votre entreprise, une seule plateforme.</p>
        </div>
      </aside>
    </div>
  `,
  styleUrls: ['../login/login.scss']
})
export class ConfirmationInscription implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly service = inject(PlateformeService);

  readonly nomPlateforme = environment.nomPlateforme;
  readonly erreur = signal<string | null>(null);

  ngOnInit(): void {
    const jeton = this.route.snapshot.queryParamMap.get('jeton') ?? '';
    if (!/^[0-9a-f]{64}$/.test(jeton)) {
      this.erreur.set('Ce lien est incomplet : ouvrez-le directement depuis l\'e-mail recu.');
      return;
    }
    this.service.confirmerInscription(jeton).subscribe({
      next: (reponse) => {
        this.auth.ouvrirSession(reponse);
        void this.router.navigateByUrl(this.auth.pageAccueil(), { replaceUrl: true });
      },
      error: (r) => this.erreur.set((r as { error?: { message?: string } })?.error?.message
        ?? 'Le serveur ne repond pas. Reessayez dans un instant.')
    });
  }
}
