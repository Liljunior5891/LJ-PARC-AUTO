import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Sanction, TYPES_SANCTION } from '../../../core/models/ecole';
import { Eleve } from '../../../core/models/examen';
import { EcoleService } from '../../../core/services/ecole.service';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Sanctions de la classe ; le parent est prevenu par WhatsApp. */
@Component({
  selector: 'app-discipline-ecole',
  imports: [FormsModule, DatePipe, Modale, ChoixEcole],
  templateUrl: './discipline-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class DisciplineEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  private readonly auth = inject(AuthService);
  readonly admin = this.auth.aRole('ADMIN');
  readonly peutSanctionner = this.auth.aRole('ADMIN', 'SECRETARIAT_ECOLE', 'SURVEILLANT');
  readonly types = TYPES_SANCTION;

  readonly liste = signal<Sanction[]>([]);
  readonly eleves = signal<Eleve[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly ouvert = signal(false);
  readonly erreurFormulaire = signal<string | null>(null);
  formulaire = this.vide();

  libelle(code: string): string {
    return this.types.find((t) => t.code === code)?.libelle ?? code;
  }

  private vide() {
    return { eleveId: null as number | null, date: new Date().toISOString().slice(0, 10), type: 'AVERTISSEMENT', motif: '', jours: 0 };
  }

  charger(): void {
    const c = this.ctx.classeId(), e = this.ctx.etablissement();
    if (!c || !e) {
      this.liste.set([]);
      return;
    }
    this.service.sanctions(c).subscribe({ next: (l) => this.liste.set(l), error: (x) => this.erreur.set(x?.error?.message ?? 'Chargement impossible.') });
    this.service.eleves(e.id, c).subscribe((l) => this.eleves.set(l));
  }

  ouvrir(): void {
    this.formulaire = this.vide();
    this.erreurFormulaire.set(null);
    this.ouvert.set(true);
  }

  enregistrer(): void {
    this.service.sanctionner(this.formulaire).subscribe({
      next: () => {
        this.ouvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  supprimer(s: Sanction): void {
    if (window.confirm(`Supprimer la sanction de ${s.eleve} du ${s.date} ?`)) {
      this.service.supprimerSanction(s.id).subscribe(() => this.charger());
    }
  }
}
