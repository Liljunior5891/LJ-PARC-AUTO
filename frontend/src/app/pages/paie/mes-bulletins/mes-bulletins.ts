import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { Bulletin, STATUTS_BULLETIN, libelleMois } from '../../../core/models/paie';
import { Societe } from '../../../core/models/parametrage';
import { PaieService } from '../../../core/services/paie.service';
import { SocieteService } from '../../../core/services/societe.service';
import { imprimerBulletins } from '../../../shared/bulletin-paie';

/** Bulletins valides de l'employe connecte, a consulter et imprimer. */
@Component({
  selector: 'app-mes-bulletins',
  imports: [DecimalPipe],
  template: `
    <div class="entete-page">
      <div>
        <h1>Mes bulletins de paie</h1>
        <p class="sous-titre">Vos bulletins valides par l'entreprise.</p>
      </div>
    </div>
    @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }
    @if (bulletins(); as liste) {
      <div class="liste">
        @for (b of liste; track b.id) {
          <div class="carte bulletin">
            <div>
              <strong class="mois">{{ libelleMois(b.mois) }}</strong>
              <small>Brut {{ b.brut | number: '1.0-0' }} F · {{ statuts[b.statut] }}</small>
            </div>
            <div class="net"><span>Net</span><strong>{{ b.netAPayer | number: '1.0-0' }} F</strong></div>
            <button class="bouton secondaire" type="button" (click)="imprimer(b)">🖨 Imprimer</button>
          </div>
        } @empty {
          <p class="message vide">Aucun bulletin pour le moment. S'il en manque, demandez au responsable RH de relier votre fiche a votre compte.</p>
        }
      </div>
    }
  `,
  styles: [`
    .liste { display: flex; flex-direction: column; gap: 0.6rem; max-width: 720px; }
    .bulletin { display: flex; align-items: center; gap: 1rem; padding: 0.9rem 1.1rem; }
    .bulletin > div:first-child { display: flex; flex: 1; flex-direction: column; }
    .mois { text-transform: capitalize; }
    small { color: var(--couleur-texte-doux); }
    .net { display: flex; flex-direction: column; align-items: flex-end; }
    .net span { color: var(--couleur-texte-doux); font-size: 0.75rem; }
    .net strong { font-size: 1.15rem; }
  `]
})
export class MesBulletins implements OnInit {
  private readonly service = inject(PaieService);
  private readonly societes = inject(SocieteService);
  readonly statuts = STATUTS_BULLETIN;
  readonly libelleMois = libelleMois;
  readonly bulletins = signal<Bulletin[] | null>(null);
  readonly erreur = signal<string | null>(null);
  private societe: Societe | null = null;

  ngOnInit(): void {
    this.service.mesBulletins().subscribe({
      next: (b) => this.bulletins.set(b),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement de vos bulletins impossible.')
    });
    this.societes.lire().subscribe({ next: (s) => (this.societe = s), error: () => undefined });
  }

  imprimer(b: Bulletin): void {
    imprimerBulletins([b], this.societe);
  }
}
