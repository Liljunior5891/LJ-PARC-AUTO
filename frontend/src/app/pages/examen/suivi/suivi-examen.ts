import { DatePipe } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import {
  EtatLigneSuivi,
  IncidentCopie,
  LIBELLES_ETAT_SUIVI,
  LIBELLES_INCIDENT,
  LIBELLES_PHASE,
  LigneSuivi,
  SuiviExamen
} from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';

/**
 * Suivi en direct d'un examen : qui n'a pas commence, qui compose, qui est
 * sorti ou bloque, qui a remis. Rafraichi toutes les 10 secondes.
 */
@Component({
  selector: 'app-suivi-examen',
  imports: [FormsModule, RouterLink, DatePipe, Modale],
  templateUrl: './suivi-examen.html',
  styleUrl: './suivi-examen.scss'
})
export class SuiviExamenPage implements OnInit, OnDestroy {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  private minuterie?: ReturnType<typeof setInterval>;

  readonly suivi = signal<SuiviExamen | null>(null);
  readonly filtre = signal<EtatLigneSuivi | ''>('');
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly journal = signal<{ ligne: LigneSuivi; incidents: IncidentCopie[] } | null>(null);
  readonly ajoutTemps = signal<LigneSuivi | null>(null);
  readonly aRemettre = signal<LigneSuivi | null>(null);
  minutes = 10;

  readonly libellesEtat = LIBELLES_ETAT_SUIVI;
  readonly libellesPhase = LIBELLES_PHASE;
  readonly peutAgir = this.auth.aRole('ADMIN', 'SURVEILLANT', 'PROF');

  readonly lignes = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return (this.suivi()?.lignes ?? []).filter((l) => (!this.filtre() || l.etat === this.filtre())
      && (!q || [l.eleve, l.matricule, l.classe].some((v) => v?.toLowerCase().includes(q))));
  });

  private id = 0;

  ngOnInit(): void {
    this.id = Number(this.route.snapshot.paramMap.get('id'));
    this.charger();
    this.minuterie = setInterval(() => this.charger(), 10_000);
  }

  ngOnDestroy(): void {
    clearInterval(this.minuterie);
  }

  charger(): void {
    this.service.suivi(this.id).subscribe({
      next: (s) => {
        this.suivi.set(s);
        this.erreur.set(null);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  etats(): EtatLigneSuivi[] {
    return ['PAS_COMMENCE', 'EN_COURS', 'VERROUILLEE', 'TEMPS_ECOULE', 'REMISE', 'ABSENT'];
  }

  /** Minutes restantes d'une copie en cours, d'apres l'heure du serveur. */
  restant(l: LigneSuivi): number | null {
    const s = this.suivi();
    if (!s || !l.finPrevue || (l.etat !== 'EN_COURS' && l.etat !== 'VERROUILLEE')) {
      return null;
    }
    return Math.max(0, Math.ceil((new Date(l.finPrevue).getTime() - new Date(s.maintenant).getTime()) / 60000));
  }

  ouvrirJournal(l: LigneSuivi): void {
    if (!l.copieId) {
      return;
    }
    this.service.incidents(l.copieId).subscribe({ next: (i) => this.journal.set({ ligne: l, incidents: i }) });
  }

  libelleIncident(type: string): string {
    return LIBELLES_INCIDENT[type] ?? type;
  }

  debloquer(l: LigneSuivi): void {
    if (l.copieId) {
      this.service.debloquer(l.copieId).subscribe({
        next: () => this.charger(),
        error: (e) => this.erreur.set(e?.error?.message ?? 'Deblocage impossible.')
      });
    }
  }

  confirmerTemps(): void {
    const l = this.ajoutTemps();
    if (!l?.copieId) {
      return;
    }
    this.service.ajouterTemps(l.copieId, Number(this.minutes)).subscribe({
      next: () => {
        this.ajoutTemps.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ajout impossible.')
    });
  }

  confirmerRemise(): void {
    const l = this.aRemettre();
    if (!l?.copieId) {
      return;
    }
    this.service.remettre(l.copieId).subscribe({
      next: () => {
        this.aRemettre.set(null);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Remise impossible.')
    });
  }
}
