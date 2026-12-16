import { KeyValuePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { LieuPresence } from '../../../core/models/presence';
import { FormatColonne, Rapport } from '../../../core/models/rapport';
import { PresenceService } from '../../../core/services/presence.service';
import { FormatExport, enregistrerFichier } from '../../../core/services/rapport.service';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { IconeTrait } from '../../../shared/icone-trait';
import { datesDePeriode } from '../../../shared/periodes';

/** Rapports de presence, sur le modele des autres modules : affiches, puis exportes en Excel, PDF ou CSV a l'identique. */
@Component({
  selector: 'app-rapports-presence',
  imports: [FiltrePeriode, IconeTrait, KeyValuePipe, FormsModule],
  templateUrl: './rapports-presence.html',
  styleUrls: ['../../pdv/rapports/rapports.scss', '../../agences/rapports/rapports-agences.scss']
})
export class RapportsPresence implements OnInit {
  private readonly service = inject(PresenceService);

  readonly catalogue = [
    { code: 'RECAPITULATIF', libelle: 'Récapitulatif par employé' },
    { code: 'RETARDS_ABSENCES', libelle: 'Retards et absences' },
    { code: 'CONGES', libelle: 'Congés et permissions' }
  ];
  readonly formats: { code: FormatExport; libelle: string }[] = [
    { code: 'xlsx', libelle: '⤓ Excel' }, { code: 'pdf', libelle: '⤓ PDF' }, { code: 'csv', libelle: '⤓ CSV' }
  ];
  readonly couleurs = ['bleu', 'vert', 'orange', 'violet'];
  readonly lieux = signal<LieuPresence[]>([]);
  readonly rapport = signal<Rapport | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly exportEnCours = signal<FormatExport | null>(null);

  type = this.catalogue[0].code;
  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  lieuId: number | null = null;

  ngOnInit(): void {
    this.charger();
    this.service.lieux().subscribe({ next: (l) => this.lieux.set(l) });
  }

  choisir(code: string): void {
    this.type = code;
    this.charger();
  }

  charger(): void {
    if (!this.du || !this.au || this.du > this.au) {
      return;
    }
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.rapport(this.type, this.du, this.au, this.lieuId).subscribe({
      next: (r) => {
        this.chargement.set(false);
        this.rapport.set(r);
      },
      error: (e) => {
        this.chargement.set(false);
        this.rapport.set(null);
        this.erreur.set(e?.error?.message ?? 'Rapport impossible.');
      }
    });
  }

  exporter(format: FormatExport): void {
    this.exportEnCours.set(format);
    this.erreur.set(null);
    this.service.exporterRapport(this.type, format, this.du, this.au, this.lieuId).subscribe({
      next: (f) => {
        this.exportEnCours.set(null);
        enregistrerFichier(f);
      },
      error: () => {
        // Le detail du refus arrive dans un blob : le rapport a l'ecran, lui, l'affiche en clair.
        this.exportEnCours.set(null);
        this.erreur.set('Export impossible : réessayez dans une minute.');
      }
    });
  }

  numerique(format: FormatColonne): boolean {
    return format === 'NOMBRE' || format === 'POURCENT';
  }

  texte(valeur: unknown, format: FormatColonne): string {
    if (valeur === null || valeur === undefined || valeur === '') {
      return '';
    }
    switch (format) {
      case 'NOMBRE':
        return Number(valeur).toLocaleString('fr-FR');
      case 'POURCENT':
        return Number(valeur).toLocaleString('fr-FR') + ' %';
      case 'DATE':
        return new Date(String(valeur)).toLocaleDateString('fr-FR');
      case 'DATE_HEURE':
        return new Date(String(valeur)).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' });
      default:
        return String(valeur);
    }
  }
}
