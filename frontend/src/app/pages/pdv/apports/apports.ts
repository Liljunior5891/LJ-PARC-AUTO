import { DatePipe, DecimalPipe, LowerCasePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  ApportPdv,
  DestinationApport,
  FormulaireApport,
  MODES_VERSEMENT_APPORT,
  ModeVersementApport,
  SyntheseApports
} from '../../../core/models/apports-pdv';
import { ApportsPdvService } from '../../../core/services/apports-pdv.service';
import { Modale } from '../../../shared/modale';
import { datesDePeriode } from '../../../shared/periodes';
import { FiltrePeriode } from '../../../shared/filtre-periode';
import { SaisieNombre } from '../../../shared/saisie-nombre';

/** Formulaire de saisie d'un apport. */
interface Saisie {
  /** Associe choisi, ou 'autre' pour un nom libre. */
  apporteur: number | 'autre' | null;
  apporteurNom: string;
  montant: number | null;
  modeVersement: ModeVersementApport;
  destination: DestinationApport;
  sessionId: number | null;
  coffreId: number | null;
  dateApport: string;
  reference: string;
  observations: string;
  fichier: File | null;
  /** Compte special des produits finances, si l'apport sert a les acheter. */
  compteSpecialId: number | null;
}

/**
 * Apports de fonds des associes : l'argent mis dans l'entreprise pour la faire
 * tourner. Il entre a la banque, dans une caisse ouverte ou dans le coffre d'un
 * gerant, et n'est ni une vente ni un benefice.
 */
@Component({
  selector: 'app-apports-pdv',
  imports: [SaisieNombre, FiltrePeriode, DatePipe, DecimalPipe, LowerCasePipe, FormsModule, Modale, RouterLink],
  templateUrl: './apports.html',
  styleUrl: './apports.scss'
})
export class ApportsPdv implements OnInit {
  private readonly service = inject(ApportsPdvService);

  readonly modes = MODES_VERSEMENT_APPORT;
  filtre = datesDePeriode('CE_MOIS');

  readonly synthese = signal<SyntheseApports | null>(null);
  readonly formulaire = signal<FormulaireApport | null>(null);
  readonly chargement = signal(true);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly envoi = signal(false);

  readonly saisie = signal<Saisie | null>(null);
  readonly erreurSaisie = signal<string | null>(null);
  readonly annulation = signal<{ apport: ApportPdv; motif: string } | null>(null);
  readonly erreurAnnulation = signal<string | null>(null);

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.lister(this.filtre.du, this.filtre.au).subscribe({
      next: (s) => {
        this.synthese.set(s);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement des apports impossible.');
      }
    });
  }

  // ------------------------------------------------------------- saisie

  nouveau(): void {
    this.erreurSaisie.set(null);
    this.succes.set(null);
    this.service.formulaire().subscribe({
      next: (f) => {
        this.formulaire.set(f);
        this.saisie.set({
          apporteur: f.associes.length === 1 ? f.associes[0].id : null,
          apporteurNom: '',
          montant: null,
          modeVersement: 'VIREMENT',
          destination: 'BANQUE',
          sessionId: f.sessions.length === 1 ? f.sessions[0].id : null,
          coffreId: f.coffres.length === 1 ? f.coffres[0].id : null,
          dateApport: datesDePeriode('AUJOURDHUI').du,
          reference: '',
          observations: '',
          fichier: null,
          compteSpecialId: null
        });
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  /** Caisse et coffre ne recoivent que des especes ; la banque, tout moyen. */
  choisirDestination(s: Saisie, destination: DestinationApport): void {
    s.destination = destination;
    if (destination !== 'BANQUE') {
      s.modeVersement = 'ESPECES';
    }
  }

  /** Comptes speciaux que l'associe choisi finance. */
  comptesDe(s: Saisie): { id: number; libelle: string }[] {
    const associe = s.apporteur;
    if (associe === null || associe === 'autre') {
      return [];
    }
    return (this.formulaire()?.comptesSpeciaux ?? []).filter((c) => c.associes.includes(associe));
  }

  choisirFichier(s: Saisie, evenement: Event): void {
    const fichiers = (evenement.target as HTMLInputElement).files;
    s.fichier = fichiers && fichiers.length ? fichiers[0] : null;
  }

  enregistrer(): void {
    const s = this.saisie();
    if (!s || this.envoi()) {
      return;
    }
    if (s.apporteur === null || (s.apporteur === 'autre' && !s.apporteurNom.trim())) {
      this.erreurSaisie.set("Choisissez l'associe qui apporte, ou saisissez le nom de l'apporteur.");
      return;
    }
    if (!(Number(s.montant) > 0)) {
      this.erreurSaisie.set('Indiquez le montant apporte.');
      return;
    }
    if (s.destination === 'CAISSE' && !s.sessionId) {
      this.erreurSaisie.set('Choisissez la caisse ouverte qui recoit les especes.');
      return;
    }
    if (s.destination === 'COFFRE' && !s.coffreId) {
      this.erreurSaisie.set('Choisissez le coffre qui recoit les especes.');
      return;
    }
    this.envoi.set(true);
    this.erreurSaisie.set(null);
    this.service.enregistrer({
      associeId: s.apporteur === 'autre' ? null : s.apporteur,
      apporteurNom: s.apporteur === 'autre' ? s.apporteurNom.trim() : null,
      montant: Number(s.montant),
      dateApport: s.destination === 'BANQUE' ? s.dateApport : null,
      modeVersement: s.destination === 'BANQUE' ? s.modeVersement : 'ESPECES',
      reference: s.reference.trim() || null,
      destination: s.destination,
      sessionId: s.destination === 'CAISSE' ? s.sessionId : null,
      coffreId: s.destination === 'COFFRE' ? s.coffreId : null,
      observations: s.observations.trim() || null,
      compteSpecialId: s.apporteur === 'autre' ? null : s.compteSpecialId
    }).subscribe({
      next: (a) => {
        const fin = () => {
          this.envoi.set(false);
          this.saisie.set(null);
          this.succes.set(`Apport ${a.numero} de ${a.montant.toLocaleString('fr-FR')} F enregistre : ${a.destinationLibelle}.`);
          this.charger();
        };
        if (s.fichier) {
          this.service.joindrePiece(a.id, s.fichier).subscribe({
            next: fin,
            error: () => {
              fin();
              this.erreur.set(`L'apport ${a.numero} est enregistre, mais sa piece n'a pas pu etre jointe.`);
            }
          });
        } else {
          fin();
        }
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreurSaisie.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  // ------------------------------------------------------------- pieces

  voirPiece(a: ApportPdv): void {
    this.service.piece(a.id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        window.open(url, '_blank');
        setTimeout(() => URL.revokeObjectURL(url), 60_000);
      },
      error: () => this.erreur.set('Piece introuvable.')
    });
  }

  joindrePiece(a: ApportPdv, evenement: Event): void {
    const fichiers = (evenement.target as HTMLInputElement).files;
    if (!fichiers || !fichiers.length) {
      return;
    }
    this.service.joindrePiece(a.id, fichiers[0]).subscribe({
      next: () => {
        this.succes.set(`Piece jointe a l'apport ${a.numero}.`);
        this.charger();
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Piece non jointe.')
    });
  }

  // ---------------------------------------------------------- annulation

  confirmerAnnulation(): void {
    const a = this.annulation();
    if (!a || this.envoi()) {
      return;
    }
    if (!a.motif.trim()) {
      this.erreurAnnulation.set("Indiquez le motif de l'annulation.");
      return;
    }
    this.envoi.set(true);
    this.erreurAnnulation.set(null);
    this.service.annuler(a.apport.id, a.motif.trim()).subscribe({
      next: (r) => {
        this.envoi.set(false);
        this.annulation.set(null);
        this.succes.set(`Apport ${r.numero} annule.`);
        this.charger();
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreurAnnulation.set(e?.error?.message ?? 'Annulation impossible.');
      }
    });
  }
}
