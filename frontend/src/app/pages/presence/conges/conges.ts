import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { CongePresence, CongeRequete, EmployePresence, TYPES_CONGE } from '../../../core/models/presence';
import { PresenceService } from '../../../core/services/presence.service';
import { Modale } from '../../../shared/modale';
import { dateIso } from '../../../shared/periodes';

/**
 * Conges et permissions : absences autorisees, en jours entiers. La liste montre
 * l'annee entiere, et non le mois en cours, pour garder sous les yeux les conges a venir.
 */
@Component({
  selector: 'app-conges-presence',
  imports: [DatePipe, FormsModule, Modale],
  templateUrl: './conges.html',
  styleUrl: '../_presence-commun.scss'
})
export class CongesPresence implements OnInit {
  private readonly service = inject(PresenceService);
  /** Enregistrer un conge : administrateur et gerant ; un responsable de lieu consulte seulement. */
  readonly peutGerer = inject(AuthService).aRole('ADMIN', 'GERANT');

  readonly types = TYPES_CONGE;
  readonly aujourdhui = dateIso(new Date());
  readonly annees = [1, 0, -1, -2].map((n) => new Date().getFullYear() + n);
  readonly annee = signal(new Date().getFullYear());
  readonly recherche = signal('');
  readonly conges = signal<CongePresence[]>([]);
  readonly employes = signal<EmployePresence[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly edition = signal<CongePresence | 'nouvelle' | null>(null);
  formulaire: CongeRequete = this.vide();

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.conges().filter((c) => !q || `${c.employe} ${c.matricule} ${c.typeLibelle} ${c.motif ?? ''}`.toLowerCase().includes(q));
  });

  ngOnInit(): void {
    this.charger();
    if (this.peutGerer) {
      this.service.employes().subscribe({ next: (e) => this.employes.set(e) });
    }
  }

  changerAnnee(annee: number): void {
    this.annee.set(annee);
    this.charger();
  }

  etat(c: CongePresence): { libelle: string; classe: string } {
    if (c.au < this.aujourdhui) {
      return { libelle: 'Passé', classe: '' };
    }
    return c.du > this.aujourdhui ? { libelle: 'À venir', classe: 'en_mission' } : { libelle: 'En cours', classe: 'disponible' };
  }

  ouvrir(c: CongePresence | 'nouvelle'): void {
    this.formulaire = c === 'nouvelle' ? this.vide()
      : { employeId: c.employeId, type: c.type, du: c.du, au: c.au, motif: c.motif ?? '' };
    this.erreurFormulaire.set(null);
    this.edition.set(c);
  }

  /** Employes proposes : les actifs, et celui de l'absence modifiee meme s'il est parti. */
  choix(): EmployePresence[] {
    return this.employes().filter((e) => e.actif || e.id === this.formulaire.employeId);
  }

  /** Le dernier jour suit le premier : une permission d'un jour se saisit en un geste. */
  premierJour(du: string): void {
    this.formulaire.du = du;
    if (!this.formulaire.au || this.formulaire.au < du) {
      this.formulaire.au = du;
    }
  }

  enregistrer(): void {
    const edition = this.edition();
    if (!edition) {
      return;
    }
    const requete = edition === 'nouvelle' ? this.service.creerConge(this.formulaire)
      : this.service.modifierConge(edition.id, this.formulaire);
    requete.subscribe({
      next: () => {
        this.edition.set(null);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(c: CongePresence): void {
    this.service.supprimerConge(c.id).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private charger(): void {
    this.service.conges(`${this.annee()}-01-01`, `${this.annee()}-12-31`).subscribe({
      next: (c) => {
        this.erreur.set(null);
        this.conges.set(c);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  private vide(): CongeRequete {
    return { employeId: null, type: 'CONGE', du: '', au: '', motif: '' };
  }
}
