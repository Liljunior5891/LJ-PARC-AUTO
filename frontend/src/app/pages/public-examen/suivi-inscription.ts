import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { SuiviInscription } from '../../core/models/examen';
import { PublicExamenService } from '../../core/services/public-examen.service';

/**
 * Suivi d'une inscription a un concours (lien personnel envoye par WhatsApp) :
 * attend la confirmation du paiement, puis montre une seule fois les identifiants.
 */
@Component({
  selector: 'app-suivi-inscription',
  imports: [RouterLink, DatePipe, DecimalPipe],
  template: `
    <div class="page-eleve">
      <div class="marque"><img src="nova-detoure.png" alt="" /><strong>Nova Examen</strong><span>Inscription au concours</span></div>
      @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }
      @if (suivi(); as s) {
        <div class="carte-eleve">
          <h1>{{ s.concours }}</h1>
          <p class="doux">Epreuve en ligne entre le {{ s.debut | date: 'dd/MM/yyyy HH:mm' }} et le {{ s.fin | date: 'dd/MM/yyyy HH:mm' }}
            @if (s.montant) { · frais {{ s.montant | number: '1.0-0' }} FCFA }</p>
          @if (s.statut === 'EN_ATTENTE') {
            <p class="attente"><span class="sablier">⏳</span> {{ s.message }}</p>
          } @else {
            <p>{{ s.message }}</p>
          }
          @if (s.statut === 'PAYEE' && s.matricule) {
            <div class="identifiants">
              <p>Adresse : <b>{{ origine }}/eleve</b></p>
              <p>Code etablissement : <b>{{ s.codeEtablissement }}</b></p>
              <p>Matricule : <b>{{ s.matricule }}</b></p>
              @if (s.motDePasse) { <p>Mot de passe provisoire : <b>{{ s.motDePasse }}</b></p>
                <p class="doux">Notez-le ou faites une capture d'ecran : il ne sera plus affiche. Vous le changerez a la premiere connexion.</p> }
            </div>
            <p><a class="bouton large" routerLink="/eleve">Aller a l'espace eleve</a></p>
          }
          @if (s.statut === 'ECHOUEE') {
            <p><a class="bouton" [routerLink]="['/concours', code]">Se reinscrire</a></p>
          }
        </div>
      }
    </div>
  `,
  styleUrls: ['../eleve/_eleve.scss', './public-examen.scss']
})
export class SuiviInscriptionPage implements OnInit, OnDestroy {
  private readonly service = inject(PublicExamenService);
  private readonly route = inject(ActivatedRoute);

  readonly code = this.route.snapshot.paramMap.get('code') ?? '';
  private readonly jeton = this.route.snapshot.paramMap.get('jeton') ?? '';
  readonly origine = window.location.origin;
  readonly suivi = signal<SuiviInscription | null>(null);
  readonly erreur = signal<string | null>(null);
  private minuterie: ReturnType<typeof setTimeout> | null = null;

  ngOnInit(): void {
    // Juste apres l'inscription, la reponse est deja la (avec un eventuel mot de passe montre une seule fois).
    const recu = history.state?.suivi as SuiviInscription | undefined;
    if (recu) {
      this.recevoir(recu);
    } else {
      this.charger();
    }
  }

  ngOnDestroy(): void {
    if (this.minuterie) {
      clearTimeout(this.minuterie);
    }
  }

  private charger(): void {
    this.service.suivi(this.code, this.jeton).subscribe({
      next: (s) => this.recevoir(s),
      error: (e) => this.erreur.set(e?.status === 404 ? 'Lien de suivi inconnu.' : e?.error?.message ?? 'Suivi indisponible.')
    });
  }

  private recevoir(s: SuiviInscription): void {
    // Un mot de passe deja affiche n'est pas efface par une nouvelle lecture.
    const avant = this.suivi();
    this.suivi.set(avant?.motDePasse && !s.motDePasse ? { ...s, motDePasse: avant.motDePasse } : s);
    if (s.statut === 'EN_ATTENTE') {
      this.minuterie = setTimeout(() => this.charger(), 5000);
    }
  }
}
