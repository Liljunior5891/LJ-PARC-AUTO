import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Lecon } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { Modale } from '../../../shared/modale';
import { datesDePeriode } from '../../../shared/periodes';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Cahier de texte d'une classe : l'administrateur ecrit partout, un prof dans ses cours, les autres lisent. */
@Component({
  selector: 'app-cahier-ecole',
  imports: [FormsModule, DatePipe, FiltrePeriode, Modale, ChoixEcole],
  templateUrl: './cahier-ecole.html',
  styleUrl: '../_ecole.scss',
  styles: '.texte-long { white-space: pre-line; min-width: 200px; }'
})
export class CahierEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  private readonly auth = inject(AuthService);
  private readonly admin = this.auth.aRole('ADMIN');

  readonly liste = signal<Lecon[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly ouvert = signal(false);
  readonly fiche = signal<Lecon | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  private readonly mesCours = signal<{ classeId: number; matiereId: number }[]>([]);
  readonly matieres = computed(() => this.ctx.matieres().filter((m) => this.admin
    || this.mesCours().some((c) => c.classeId === this.ctx.classeId() && c.matiereId === m.id)));
  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  formulaire = this.vide();

  constructor() {
    if (!this.admin && this.auth.aRole('PROF')) {
      this.service.mesCours().subscribe((l) => this.mesCours.set(l));
    }
  }

  private vide() {
    return { matiereId: null as number | null, dateCours: new Date().toLocaleDateString('sv-SE'), lecon: '', devoirs: '', devoirsPour: '' };
  }

  modifiable(l: Lecon): boolean {
    return this.matieres().some((m) => m.id === l.matiereId);
  }

  charger(): void {
    const c = this.ctx.classeId();
    this.erreur.set(null);
    if (!c || !this.du || !this.au) {
      this.liste.set([]);
      return;
    }
    this.service.cahier(c, this.du, this.au).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  ouvrir(l: Lecon | null): void {
    this.fiche.set(l);
    this.erreurFormulaire.set(null);
    this.formulaire = l ? { matiereId: l.matiereId, dateCours: l.dateCours, lecon: l.lecon, devoirs: l.devoirs ?? '', devoirsPour: l.devoirsPour ?? '' }
      : { ...this.vide(), matiereId: this.matieres().length === 1 ? this.matieres()[0].id : null };
    this.ouvert.set(true);
  }

  enregistrer(): void {
    const f = this.formulaire;
    const devoirs = f.devoirs.trim() || null;
    this.service.enregistrerLecon(this.fiche()?.id ?? null, { classeId: this.ctx.classeId(), matiereId: f.matiereId, dateCours: f.dateCours,
      lecon: f.lecon, devoirs, devoirsPour: devoirs && f.devoirsPour ? f.devoirsPour : null }).subscribe({
      next: () => this.fermer(),
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(): void {
    this.service.supprimerLecon(this.fiche()!.id).subscribe({
      next: () => this.fermer(),
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  private fermer(): void {
    this.ouvert.set(false);
    this.charger();
  }
}
