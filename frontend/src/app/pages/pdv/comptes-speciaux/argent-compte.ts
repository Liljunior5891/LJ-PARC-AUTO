import { Injectable, inject, signal } from '@angular/core';
import { DestinationApport, FormulaireApport, MODES_VERSEMENT_APPORT, ModeVersementApport } from '../../../core/models/apports-pdv';
import { DetailCompte } from '../../../core/models/comptes-speciaux';
import { ApportsPdvService } from '../../../core/services/apports-pdv.service';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { datesDePeriode } from '../../../shared/periodes';
import { SuiviComptes } from './suivi-comptes';

interface SaisieArgent {
  associeId: number | null;
  montant: number | null;
  origine: 'DEJA' | 'ARRIVE';
  mode: ModeVersementApport;
  destination: DestinationApport;
  sessionId: number | null;
  coffreId: number | null;
  reference: string;
  dateApport: string;
  libelle: string;
}

/** L'argent ajoute a un compte, deja dans l'entreprise ou qui arrive. */
@Injectable()
export class ArgentCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly apports = inject(ApportsPdvService);
  private readonly suivi = inject(SuiviComptes);

  readonly modes = MODES_VERSEMENT_APPORT;
  readonly saisieArgent = signal<SaisieArgent | null>(null);
  readonly formulaireApport = signal<FormulaireApport | null>(null);

  /** Un seul bouton pour l'argent : deja dans l'entreprise (ecriture) ou qui arrive (apport de fonds). */
  ajouterArgent(d: DetailCompte): void {
    this.suivi.erreurSaisie.set(null);
    this.apports.formulaire().subscribe({
      next: (f) => {
        this.formulaireApport.set(f);
        this.saisieArgent.set({ associeId: d.compte.financeurs[0]?.associeId ?? null, montant: null, origine: 'ARRIVE',
          mode: 'VIREMENT', destination: 'BANQUE', sessionId: f.sessions[0]?.id ?? null, coffreId: f.coffres[0]?.id ?? null,
          reference: '', dateApport: datesDePeriode('AUJOURDHUI').du, libelle: '' });
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  changerApporteur(s: SaisieArgent): void {
    if (s.associeId === null) {
      s.origine = 'DEJA';
    }
    this.saisieArgent.set({ ...s });
  }

  enregistrerArgent(): void {
    const s = this.saisieArgent();
    const d = this.suivi.detail();
    if (!s || !d || this.suivi.envoi()) {
      return;
    }
    if (!(Number(s.montant) > 0)) {
      this.suivi.erreurSaisie.set('Indiquez le montant.');
      return;
    }
    const arrive = s.origine === 'ARRIVE' && s.associeId !== null;
    if (arrive && s.destination === 'CAISSE' && !s.sessionId) {
      this.suivi.erreurSaisie.set('Aucune caisse ouverte : choisissez la banque ou un coffre.');
      return;
    }
    if (arrive && s.destination === 'COFFRE' && !s.coffreId) {
      this.suivi.erreurSaisie.set('Choisissez le coffre.');
      return;
    }
    this.suivi.envoi.set(true);
    const fini = (texte: string) => {
      this.suivi.envoi.set(false);
      this.saisieArgent.set(null);
      this.suivi.succes.set(texte);
      this.suivi.charger();
    };
    if (arrive) {
      this.apports.enregistrer({ associeId: s.associeId, apporteurNom: null, montant: Number(s.montant),
        dateApport: s.dateApport || null, modeVersement: s.mode, reference: s.reference.trim() || null,
        destination: s.destination, sessionId: s.destination === 'CAISSE' ? s.sessionId : null,
        coffreId: s.destination === 'COFFRE' ? s.coffreId : null, observations: s.libelle.trim() || null,
        compteSpecialId: d.compte.id }).subscribe({
        next: (a) => fini(`Apport ${a.numero} enregistre : il entre dans la tresorerie et dans le compte.`),
        error: (e) => this.suivi.echec(e)
      });
    } else {
      this.service.ecrire(d.compte.id, s.associeId === null ? 'AFFECTATION' : 'OUVERTURE', s.associeId, Number(s.montant),
        s.libelle.trim() || null).subscribe({
        next: () => fini('Argent ajoute au compte.'),
        error: (e) => this.suivi.echec(e)
      });
    }
  }
}
