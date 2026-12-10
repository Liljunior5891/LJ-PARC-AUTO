import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { EspaceEleveService } from '../../core/services/espace-eleve.service';
import { OeilMotDePasse } from '../../shared/oeil-mot-de-passe';

/** Connexion a l'espace eleve : code de l'etablissement, matricule et mot de passe. */
@Component({
  selector: 'app-connexion-eleve',
  imports: [OeilMotDePasse, FormsModule],
  template: `
    <div class="page-eleve">
      <div class="marque"><img src="nova-detoure.png" alt="" /><strong>Nova Examen</strong><span>Espace eleve</span></div>
      <form class="carte-eleve" (ngSubmit)="connecter()">
        <h1>Connexion</h1>
        <p class="doux">Les informations vous ont ete remises par votre etablissement.</p>
        @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }
        <div class="champ-eleve">
          <label for="c-code">Code de l'etablissement</label>
          <input id="c-code" name="code" class="code" required maxlength="8" autocomplete="off" [(ngModel)]="code" (blur)="verifierCode()" />
          @if (nomEtablissement()) { <span class="doux">✔ {{ nomEtablissement() }}</span> }
        </div>
        <div class="champ-eleve">
          <label for="c-mat">Matricule</label>
          <input id="c-mat" name="matricule" required maxlength="30" autocomplete="username" [(ngModel)]="matricule" />
        </div>
        <div class="champ-eleve">
          <label for="c-mdp">Mot de passe</label>
          <input id="c-mdp" name="motDePasse" type="password" required maxlength="72" autocomplete="current-password" [(ngModel)]="motDePasse" />
        </div>
        <button class="bouton large" type="submit" [disabled]="enCours() || !code.trim() || !matricule.trim() || !motDePasse">
          {{ enCours() ? 'Connexion...' : 'Se connecter' }}
        </button>
      </form>
    </div>
  `,
  styleUrl: './_eleve.scss'
})
export class ConnexionEleve implements OnInit {
  private readonly service = inject(EspaceEleveService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  code = '';
  matricule = '';
  motDePasse = '';
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly nomEtablissement = signal<string | null>(null);

  ngOnInit(): void {
    if (this.service.jeton) {
      this.router.navigate(['/eleve/examens'], { replaceUrl: true });
      return;
    }
    this.code = this.route.snapshot.queryParamMap.get('code') ?? this.service.dernierCode;
    if (this.code) {
      this.verifierCode();
    }
  }

  verifierCode(): void {
    this.nomEtablissement.set(null);
    if (this.code.trim().length >= 4) {
      this.service.etablissement(this.code).subscribe({
        next: (e) => this.nomEtablissement.set(e.nom),
        error: () => this.nomEtablissement.set(null)
      });
    }
  }

  connecter(): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.connecter(this.code, this.matricule.trim(), this.motDePasse).subscribe({
      next: () => this.router.navigate(['/eleve/examens'], { replaceUrl: true }),
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.status === 0 ? 'Pas de connexion internet.' : e?.error?.message ?? 'Connexion impossible.');
      }
    });
  }
}
