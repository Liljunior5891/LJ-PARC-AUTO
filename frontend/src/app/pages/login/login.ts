import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { InstallationService } from '../../core/services/installation.service';
import { AuthService } from '../../core/auth/auth.service';
import { AffichageCaisseService, ecranDeCaisse } from '../../core/services/affichage-caisse.service';
import { environment } from '../../../environments/environment';
import { VALIDATION_FORMULAIRE } from '../../shared/validation-formulaire';
import { IconeTrait } from '../../shared/icone-trait';

import { InstallationPriveeService } from '../../core/services/installation-privee.service';
import { MotifsFete } from '../../shared/fete/motifs-fete';
import { OeilMotDePasse } from '../../shared/oeil-mot-de-passe';
@Component({
  selector: 'app-login',
  imports: [OeilMotDePasse, MotifsFete, ReactiveFormsModule, FormsModule, RouterLink, VALIDATION_FORMULAIRE, IconeTrait],
  templateUrl: './login.html',
  styleUrl: './login.scss'
})
export class Login {
  private readonly fb = inject(FormBuilder);
  readonly installation = inject(InstallationService);
  readonly installationPrivee = inject(InstallationPriveeService);
  private readonly auth = inject(AuthService);
  private readonly affichageCaisse = inject(AffichageCaisseService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  /** Page commune a toutes les entreprises : elle porte la marque de la plateforme. */
  readonly nomPlateforme = environment.nomPlateforme;

  /** Vitrine a droite : les modules, chacun dans une couleur de la barre du logo. */
  private readonly tousLesModules = [
    { code: 'GESTION_PARC', icone: 'camion', nom: 'Gestion de parc', texte: 'GPS, coûts et rentabilité', teinte: 'bleu' },
    { code: 'POINT_DE_VENTE', icone: 'recu', nom: 'Point de vente', texte: 'Caisse, stock, même hors ligne', teinte: 'jaune' },
    { code: 'MARKETPLACE', icone: 'panier', nom: 'Marketplace', texte: 'Boutique en ligne, mobile money', teinte: 'rouge' },
    { code: 'AGENCES', icone: 'banque', nom: 'Agences multiservices', texte: 'Cash et virtuel par agence', teinte: 'vert' },
    { code: 'PRESENCE', icone: 'horloge', nom: 'Gestion de présence', texte: 'Pointage QR et GPS', teinte: 'spectre' }
  ] as const;

  /** Sur une installation privee, seuls les modules du client. */
  readonly modules = computed(() => {
    const prives = this.installationPrivee.modules();
    return this.installationPrivee.privee()
      ? this.tousLesModules.filter((m) => (prives as string[]).includes(m.code))
      : this.tousLesModules;
  });

  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  /** Renseigne lorsque l'utilisateur a ete redirige apres expiration de sa session. */
  readonly information = signal<string | null>(
    this.route.snapshot.queryParamMap.get('motif') === 'expiration'
      ? 'Votre session a expire. Reconnectez-vous pour continuer.'
      : null
  );

  /** Mot de passe bon, double authentification active : on attend le code. */
  readonly jetonDeuxFacteurs = signal<string | null>(null);
  code = '';

  readonly formulaire = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    motDePasse: ['', [Validators.required]]
  });

  soumettre(): void {
    if (this.formulaire.invalid || this.enCours()) {
      this.formulaire.markAllAsTouched();
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);

    const { email, motDePasse } = this.formulaire.getRawValue();
    this.auth.login(email, motDePasse).subscribe({
      next: (reponse) => {
        if (reponse.jetonDeuxFacteurs) {
          this.enCours.set(false);
          this.code = '';
          this.jetonDeuxFacteurs.set(reponse.jetonDeuxFacteurs);
          return;
        }
        this.entrer();
      },
      error: (erreur) => {
        this.enCours.set(false);
        this.erreur.set(
          erreur.status === 401
            ? 'Email ou mot de passe incorrect, ou compte suspendu.'
            : "Connexion au serveur impossible. Verifiez que l'API est demarree."
        );
      }
    });
  }

  /** Seconde etape : le code de l'application d'authentification, ou un code de secours. */
  validerCode(): void {
    const jeton = this.jetonDeuxFacteurs();
    if (!jeton || !this.code.trim() || this.enCours()) {
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.auth.deuxFacteurs(jeton, this.code.trim()).subscribe({
      next: () => this.entrer(),
      error: (e) => {
        this.enCours.set(false);
        const message = (e as { error?: { message?: string } })?.error?.message;
        if (e.status === 401) {
          this.jetonDeuxFacteurs.set(null);
        }
        this.erreur.set(message ?? 'Code refuse. Reessayez.');
      }
    });
  }

  annulerCode(): void {
    this.jetonDeuxFacteurs.set(null);
    this.erreur.set(null);
  }

  private entrer(): void {
    const retour = this.route.snapshot.queryParamMap.get('retour') ?? this.auth.pageAccueil();
    // Caisse ou poste de travail : il s'ouvre en plein ecran. Le clic sur « Se connecter »
    // vient d'avoir lieu, le navigateur l'accorde encore ; sinon l'ecran le reprend au premier geste.
    this.affichageCaisse.reprendrePleinEcran();
    if (this.auth.estPoste() || ecranDeCaisse(retour)) {
      this.affichageCaisse.entrerPleinEcran();
    }
    void this.router.navigateByUrl(retour);
  }
}
