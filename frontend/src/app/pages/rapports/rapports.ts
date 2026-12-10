import { KeyValuePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Camion } from '../../core/models/models';
import { RapportPdfDisponible } from '../../core/models/pilotage';
import { FormatColonne, Rapport } from '../../core/models/rapport';
import { CamionService } from '../../core/services/camion.service';
import { PilotageService } from '../../core/services/pilotage.service';
import { enregistrerFichier } from '../../core/services/rapport.service';
import { IconeTrait } from '../../shared/icone-trait';
import { PERIODES, Periode, datesDePeriode, periodeDesDates } from '../../shared/periodes';

/**
 * Rapports du parc, sur le modele du point de vente et des agences : on choisit
 * un rapport et une periode, il s'affiche (indicateurs et tableau) puis
 * s'exporte en Excel ou CSV a l'identique. Le PDF est l'edition detaillee
 * (fiches vehicule, sections), plus riche que le seul tableau.
 */
@Component({
  selector: 'app-rapports',
  imports: [IconeTrait, KeyValuePipe, FormsModule],
  templateUrl: './rapports.html',
  styleUrls: ['../pdv/rapports/rapports.scss', '../agences/rapports/rapports-agences.scss']
})
export class Rapports implements OnInit {
  private readonly service = inject(PilotageService);
  private readonly camionService = inject(CamionService);

  readonly catalogue = signal<RapportPdfDisponible[]>([]);
  readonly camions = signal<Camion[]>([]);
  readonly rapport = signal<Rapport | null>(null);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly exportEnCours = signal<string | null>(null);
  readonly couleurs = ['bleu', 'vert', 'orange', 'violet'];
  readonly choixPeriodes = PERIODES;

  type = '';
  du = datesDePeriode('CE_MOIS').du;
  au = datesDePeriode('CE_MOIS').au;
  camionId: number | null = null;

  /** Vrai si le rapport choisi se restreint a un vehicule. */
  readonly parVehicule = signal(false);

  ngOnInit(): void {
    this.service.rapportsPdf().subscribe({
      next: (c) => {
        this.catalogue.set(c);
        if (c.length) {
          this.choisir(c[0].valeur);
        }
      },
      error: () => this.erreur.set('Chargement du catalogue des rapports impossible.')
    });
    this.camionService.lister({ actif: true, size: 200 }).subscribe({
      next: (page) => this.camions.set(page.content),
      error: () => this.erreur.set('Chargement des véhicules impossible.')
    });
  }

  choisir(code: string): void {
    this.type = code;
    this.parVehicule.set(this.catalogue().find((r) => r.valeur === code)?.selectionCamions ?? false);
    this.charger();
  }

  periodeCourante(): Periode {
    return periodeDesDates(this.du, this.au);
  }

  periodeRapide(portee: Periode): void {
    // « Entre deux dates » laisse les dates telles quelles : on les modifie a cote.
    if (portee !== 'PERSONNALISEE') {
      ({ du: this.du, au: this.au } = datesDePeriode(portee));
      this.charger();
    }
  }

  charger(): void {
    if (!this.type || this.du > this.au) {
      return;
    }
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.rapportEcran(this.type, this.du, this.au, this.vehicule()).subscribe({
      next: (r) => {
        this.rapport.set(r);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.rapport.set(null);
        this.erreur.set(this.message(e, 'Rapport impossible.'));
      }
    });
  }

  exporter(format: 'xlsx' | 'pdf' | 'csv'): void {
    this.exportEnCours.set(format);
    const termine = () => this.exportEnCours.set(null);
    const echec = (e: unknown) => {
      termine();
      this.erreur.set(this.message(e, 'Export impossible.'));
    };
    if (format === 'pdf') {
      const camion = this.vehicule();
      this.service.telechargerRapportPdf(this.type, this.du, this.au, camion ? [camion] : []).subscribe({
        next: (contenu) => {
          termine();
          enregistrerFichier({ nom: `parc-${this.type.toLowerCase().replace(/_/g, '-')}-${this.du}-${this.au}.pdf`, contenu });
        },
        error: echec
      });
      return;
    }
    this.service.exporterRapportEcran(this.type, format, this.du, this.au, this.vehicule()).subscribe({
      next: (f) => {
        termine();
        enregistrerFichier(f);
      },
      error: echec
    });
  }

  numerique(format: FormatColonne): boolean {
    return format === 'NOMBRE' || format === 'MONTANT' || format === 'POURCENT';
  }

  /** Valeur affichee selon le format de la colonne. */
  texte(valeur: unknown, format: FormatColonne): string {
    if (valeur === null || valeur === undefined || valeur === '') {
      return '';
    }
    switch (format) {
      case 'MONTANT':
        return Number(valeur).toLocaleString('fr-FR', { maximumFractionDigits: 0 }) + ' F';
      case 'NOMBRE':
        return Number(valeur).toLocaleString('fr-FR', { maximumFractionDigits: 2 });
      case 'POURCENT':
        return Number(valeur).toLocaleString('fr-FR', { maximumFractionDigits: 2 }) + ' %';
      case 'DATE':
        return new Date(String(valeur)).toLocaleDateString('fr-FR');
      case 'DATE_HEURE':
        return new Date(String(valeur)).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' });
      default:
        return String(valeur);
    }
  }

  private vehicule(): number | null {
    return this.parVehicule() ? this.camionId : null;
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
