import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { JourFerie } from '../../../core/models/presence';
import { PresenceService } from '../../../core/services/presence.service';

/** Jours feries de l'entreprise, annee par annee : ces jours-la, personne n'est attendu. */
@Component({
  selector: 'app-jours-feries',
  imports: [DatePipe, FormsModule],
  template: `
    <section class="carte">
      <div class="tete">
        <h2>Jours fériés {{ annee() }}</h2>
        <button class="bouton secondaire petit" type="button" (click)="changerAnnee(-1)" aria-label="Année précédente">‹</button>
        <button class="bouton secondaire petit" type="button" (click)="changerAnnee(1)" aria-label="Année suivante">›</button>
      </div>
      @if (erreur()) { <div class="message erreur">{{ erreur() }}</div> }
      <form class="grille-formulaire" (ngSubmit)="ajouter()">
        <div class="champ">
          <label for="f-jour">Date <span class="requis">*</span></label>
          <input id="f-jour" name="jour" type="date" required [(ngModel)]="jour" />
        </div>
        <div class="champ">
          <label for="f-libelle">Nom <span class="requis">*</span></label>
          <input id="f-libelle" name="libelle" required maxlength="80" [(ngModel)]="libelle" placeholder="Ex. Fête du Travail" />
        </div>
        <div class="champ ajout">
          <button class="bouton" type="submit" [disabled]="!jour || !libelle.trim()">Ajouter</button>
        </div>
      </form>
      <div class="tableau-conteneur">
        <table class="tableau">
          <thead><tr><th>Date</th><th>Jour férié</th><th></th></tr></thead>
          <tbody>
            @for (f of feries(); track f.id) {
              <tr>
                <td>{{ f.jour | date: 'EEEE d MMMM' }}</td>
                <td>{{ f.libelle }}</td>
                <td class="actions-ligne">
                  <button class="bouton secondaire petit danger" type="button" (click)="supprimer(f)">Supprimer</button>
                </td>
              </tr>
            } @empty {
              <tr><td colspan="3"><p class="message vide">Aucun jour férié enregistré pour {{ annee() }}.</p></td></tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styleUrl: '../_presence-commun.scss',
  styles: [`
    :host { display: block; margin-top: 1rem; }
    .tete { display: flex; align-items: center; gap: 0.5rem; margin-bottom: 0.75rem; }
    .tete h2 { margin: 0 auto 0 0; }
    .ajout { align-self: end; align-items: flex-start; }
    .grille-formulaire { margin-bottom: 1rem; }
  `]
})
export class JoursFeries implements OnInit {
  private readonly service = inject(PresenceService);

  readonly annee = signal(new Date().getFullYear());
  readonly feries = signal<JourFerie[]>([]);
  readonly erreur = signal<string | null>(null);
  jour = '';
  libelle = '';

  ngOnInit(): void {
    this.charger();
  }

  changerAnnee(n: number): void {
    this.annee.update((a) => a + n);
    this.charger();
  }

  ajouter(): void {
    this.erreur.set(null);
    this.service.ajouterFerie({ jour: this.jour, libelle: this.libelle.trim() }).subscribe({
      next: (f) => {
        this.jour = '';
        this.libelle = '';
        // L'annee du jour ajoute s'affiche : il ne disparait pas aux yeux de celui qui l'a saisi.
        this.annee.set(Number(f.jour.slice(0, 4)));
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(f: JourFerie): void {
    this.erreur.set(null);
    this.service.supprimerFerie(f.id).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private charger(): void {
    this.service.joursFeries(this.annee()).subscribe({
      next: (f) => this.feries.set(f),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }
}
