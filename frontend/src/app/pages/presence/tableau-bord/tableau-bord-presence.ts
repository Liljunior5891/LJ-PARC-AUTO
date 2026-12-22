import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import {
  ETIQUETTES_STATUT_PRESENCE,
  JourPresence,
  LIBELLES_MODE_POINTAGE,
  LIBELLES_STATUT_PRESENCE,
  LieuPresence,
  LigneJour,
  StatutPresence,
  dureeMinutes
} from '../../../core/models/presence';
import { PresenceService } from '../../../core/services/presence.service';
import { Modale } from '../../../shared/modale';

/** Rafraichissement de la journee en cours. */
const INTERVALLE = 30000;

/**
 * Presences du jour : qui est arrive, a quelle heure, avec quel retard, et qui
 * manque encore. La journee en cours se met a jour toute seule.
 */
@Component({
  selector: 'app-tableau-bord-presence',
  imports: [DatePipe, DecimalPipe, FormsModule, Modale, RouterLink, NgTemplateOutlet],
  templateUrl: './tableau-bord-presence.html',
  styleUrls: ['../../tableau-bord/tableau-bord.scss', './tableau-bord-presence.scss']
})
export class TableauBordPresence implements OnInit {
  private readonly service = inject(PresenceService);
  private readonly destroyRef = inject(DestroyRef);

  /** Jour courant, avance a minuit : un ecran laisse ouvert passe tout seul au jour suivant. */
  readonly aujourdhui = signal(new Date().toISOString().slice(0, 10));
  readonly date = signal(this.aujourdhui());
  readonly lieuId = signal<number | null>(null);
  readonly filtre = signal<StatutPresence | 'TOUS'>('TOUS');
  readonly recherche = signal('');
  readonly jour = signal<JourPresence | null>(null);
  readonly lieux = signal<LieuPresence[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly libelles = LIBELLES_STATUT_PRESENCE;
  readonly etiquettes = ETIQUETTES_STATUT_PRESENCE;
  readonly modes = LIBELLES_MODE_POINTAGE;
  readonly duree = dureeMinutes;
  /** Saisie manuelle : administrateur et gerant ; un responsable de lieu suit seulement. */
  readonly peutSaisir = inject(AuthService).aRole('ADMIN', 'GERANT');
  readonly saisie = signal<LigneJour | null>(null);
  readonly erreurSaisie = signal<string | null>(null);
  heure = '';
  motif = '';

  readonly lignes = computed(() => {
    const j = this.jour();
    const f = this.filtre();
    const q = this.recherche().trim().toLowerCase();
    if (!j) {
      return [];
    }
    return j.lignes.filter((l) => (f === 'TOUS' || l.statut === f)
      && (!q || `${l.nom} ${l.matricule} ${l.fonction ?? ''}`.toLowerCase().includes(q)));
  });

  /** Minutes de retard cumulees de la journee. */
  readonly retardTotal = computed(() => (this.jour()?.lignes ?? []).reduce((t, l) => t + (l.retardMinutes || 0), 0));

  /** Part d'un compteur parmi les employes attendus, en pourcentage entier. */
  part(n: number): number {
    const attendus = this.jour()?.compteurs.attendus ?? 0;
    return attendus ? Math.round((n * 100) / attendus) : 0;
  }

  ngOnInit(): void {
    this.charger();
    this.service.lieux().subscribe({ next: (l) => this.lieux.set(l) });
    const minuterie = setInterval(() => {
      const veille = this.aujourdhui();
      const jour = new Date().toISOString().slice(0, 10);
      if (jour !== veille) {
        this.aujourdhui.set(jour);
        if (this.date() === veille) {
          this.date.set(jour);
        }
      }
      if (this.date() === this.aujourdhui() && !document.hidden) {
        this.charger();
      }
    }, INTERVALLE);
    this.destroyRef.onDestroy(() => clearInterval(minuterie));
  }

  changerDate(date: string): void {
    this.date.set(date || this.aujourdhui());
    this.charger();
  }

  decaler(jours: number): void {
    const d = new Date(this.date() + 'T12:00:00');
    d.setDate(d.getDate() + jours);
    const iso = d.toISOString().slice(0, 10);
    if (iso <= this.aujourdhui()) {
      this.changerDate(iso);
    }
  }

  changerLieu(id: number | null): void {
    this.lieuId.set(id);
    this.charger();
  }

  /** La ligne entiere ouvre la fiche : le clic du bouton ne doit pas remonter. */
  ouvrirSaisie(l: LigneJour, clic: Event): void {
    clic.stopPropagation();
    this.heure = this.jour()?.heureArrivee.slice(0, 5) ?? '';
    this.motif = '';
    this.erreurSaisie.set(null);
    this.saisie.set(l);
  }

  enregistrerSaisie(l: LigneJour): void {
    this.service.pointerManuellement({ employeId: l.employeId, jour: this.date(), heure: this.heure, motif: this.motif.trim() })
      .subscribe({
        next: () => {
          this.saisie.set(null);
          this.charger();
        },
        error: (e) => this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement impossible.')
      });
  }

  retirer(l: LigneJour, clic: Event): void {
    clic.stopPropagation();
    this.service.supprimerManuel(l.pointageId!).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  charger(): void {
    this.service.jour(this.date(), this.lieuId()).subscribe({
      next: (j) => {
        this.erreur.set(null);
        this.jour.set(j);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }
}
