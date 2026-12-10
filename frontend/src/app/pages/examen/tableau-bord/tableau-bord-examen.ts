import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Etablissement, TableauProf } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { SelecteurEtablissement } from '../selecteur-etablissement';
import { AuthService } from '../../../core/auth/auth.service';
import { IconeTrait } from '../../../shared/icone-trait';

/** Tableau de bord du prof (ses cours) ou de l'administrateur (tout l'etablissement). */
@Component({
  selector: 'app-tableau-bord-examen',
  imports: [IconeTrait, DatePipe, DecimalPipe, RouterLink, SelecteurEtablissement],
  templateUrl: './tableau-bord-examen.html',
  styleUrls: ['../../tableau-bord/tableau-bord.scss', './tableau-bord-examen.scss']
})
export class TableauBordExamen {
  readonly peutCreer = inject(AuthService).aRole('ADMIN', 'PROF');
  private readonly service = inject(ExamenService);

  readonly d = signal<TableauProf | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly aucun = signal(false);

  changer(e: Etablissement | null): void {
    this.d.set(null);
    this.aucun.set(!e);
    if (e) {
      this.service.tableauDeBord(e.id).subscribe({
        next: (t) => this.d.set(t),
        error: (err) => this.erreur.set(err?.error?.message ?? 'Chargement impossible.')
      });
    }
  }

  /** Couleur d'une moyenne sur 20 : rouge sous 10, orange sous 12, vert au-dela. */
  ton(m: number | null | undefined): string {
    return m == null ? 'calme' : m < 10 ? 'rouge' : m < 12 ? 'orange' : 'vert';
  }
}
