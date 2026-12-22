import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { CoursEdt, JOURS, SalleEcole } from '../../../core/models/ecole';
import { Prof } from '../../../core/models/examen';
import { EcoleService } from '../../../core/services/ecole.service';
import { ExamenService } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Emploi du temps de la semaine d'une classe (ou du prof connecte), salles ; sans chevauchement. */
@Component({
  selector: 'app-emploi-du-temps-ecole',
  imports: [FormsModule, Modale, ChoixEcole],
  templateUrl: './emploi-du-temps-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class EmploiDuTempsEcole {
  private readonly service = inject(EcoleService);
  private readonly examen = inject(ExamenService);
  private readonly auth = inject(AuthService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = this.auth.aRole('ADMIN');
  readonly jours = JOURS;
  readonly vue = signal<'classe' | 'moi'>(this.auth.aRole('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT') ? 'classe' : 'moi');

  readonly cours = signal<CoursEdt[]>([]);
  readonly salles = signal<SalleEcole[]>([]);
  readonly profs = signal<Prof[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly joursAffiches = computed(() => {
    const max = Math.max(5, ...this.cours().map((c) => c.jour));
    return [1, 2, 3, 4, 5, 6, 7].filter((j) => j <= Math.max(max, 6));
  });

  readonly ouvert = signal(false);
  readonly fiche = signal<CoursEdt | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  formulaire = this.vide();

  readonly salleOuverte = signal(false);
  salle = { nom: '', capacite: null as number | null };

  /** Profs qui enseignent la matiere dans la classe, en premier. */
  readonly profsProposes = computed(() => this.profs().filter((p) => p.actif));

  coursDu(jour: number): CoursEdt[] {
    return this.cours().filter((c) => c.jour === jour);
  }

  charger(): void {
    const e = this.ctx.etablissement();
    if (e) {
      this.service.salles(e.id).subscribe((l) => this.salles.set(l));
      if (this.admin) {
        this.examen.profs().subscribe((l) => this.profs.set(l));
      }
    }
    const f = this.vue() === 'moi' ? {} : { classeId: this.ctx.classeId() };
    if (this.vue() === 'classe' && !this.ctx.classeId()) {
      this.cours.set([]);
      return;
    }
    this.service.cours(f).subscribe({ next: (l) => this.cours.set(l), error: (x) => this.erreur.set(x?.error?.message ?? 'Chargement impossible.') });
  }

  changerVue(v: 'classe' | 'moi'): void {
    this.vue.set(v);
    this.charger();
  }

  private vide() {
    return { matiereId: null as number | null, profId: null as number | null, salleId: null as number | null, jour: 1, heureDebut: '08:00', heureFin: '10:00' };
  }

  ouvrir(c: CoursEdt | null, jour = 1): void {
    if (!this.admin) {
      return;
    }
    this.fiche.set(c);
    this.erreurFormulaire.set(null);
    this.formulaire = c ? { matiereId: c.matiereId, profId: c.profId, salleId: c.salleId, jour: c.jour, heureDebut: c.heureDebut.slice(0, 5), heureFin: c.heureFin.slice(0, 5) }
      : { ...this.vide(), jour };
    this.ouvert.set(true);
  }

  /** Le prof affecte a la matiere dans la classe est propose d'office. */
  matiereChoisie(): void {
    const p = this.profs().find((x) => x.cours.some((c) => c.classeId === this.ctx.classeId() && c.matiereId === this.formulaire.matiereId));
    if (p && !this.formulaire.profId) {
      this.formulaire.profId = p.id;
    }
  }

  enregistrer(): void {
    this.service.enregistrerCours(this.fiche()?.id ?? null, { classeId: this.fiche()?.classeId ?? this.ctx.classeId(), ...this.formulaire }).subscribe({
      next: () => {
        this.ouvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(): void {
    const c = this.fiche();
    if (c && window.confirm(`Retirer le cours de ${c.matiere} du ${JOURS[c.jour].toLowerCase()} ?`)) {
      this.service.supprimerCours(c.id).subscribe(() => {
        this.ouvert.set(false);
        this.charger();
      });
    }
  }

  ajouterSalle(): void {
    const e = this.ctx.etablissement();
    if (!e || !this.salle.nom) {
      return;
    }
    this.service.enregistrerSalle(null, { etablissementId: e.id, nom: this.salle.nom, capacite: this.salle.capacite, actif: true }).subscribe({
      next: () => {
        this.salle = { nom: '', capacite: null };
        this.charger();
      },
      error: (x) => this.erreur.set(x?.error?.message ?? 'Enregistrement impossible.')
    });
  }
}
