import { Injectable, inject, signal } from '@angular/core';
import { FormulaireVersement, PartFinanceur, RetraitCompte, SourceVersement, TypeRetrait } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { datesDePeriode } from '../../../shared/periodes';
import { SuiviComptes } from './suivi-comptes';

interface SaisieRetrait { part: PartFinanceur; type: TypeRetrait; montant: number | null; motif: string; }

interface SaisieVersement { retrait: RetraitCompte; source: SourceVersement; coffreId: number | null; banque: string;
  reference: string; dateVersement: string; }

interface SaisieMotif { retrait: RetraitCompte; action: 'refus' | 'annulation'; motif: string; }

/** Les retraits et departs des financeurs : demande, versement, refus et annulation. */
@Injectable()
export class RetraitsCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly suivi = inject(SuiviComptes);

  readonly saisieRetrait = signal<SaisieRetrait | null>(null);
  readonly saisieVersement = signal<SaisieVersement | null>(null);
  readonly saisieMotif = signal<SaisieMotif | null>(null);
  readonly formulaireVersement = signal<FormulaireVersement | null>(null);

  /** Ce que le financeur peut retirer maintenant : son avoir, dans la limite du solde. */
  maximumRetrait(p: PartFinanceur): number {
    const solde = this.suivi.detail()?.compte.situation.solde ?? 0;
    return Math.max(0, Math.min(p.avoir, solde));
  }

  demanderRetrait(p: PartFinanceur, type: TypeRetrait): void {
    this.suivi.erreurSaisie.set(null);
    this.saisieRetrait.set({ part: p, type, montant: null, motif: '' });
  }

  enregistrerRetrait(): void {
    const s = this.saisieRetrait();
    const d = this.suivi.detail();
    if (!s || !d || !s.part.associeId || this.suivi.envoi()) {
      return;
    }
    if (s.type === 'RETRAIT' && !(Number(s.montant) > 0)) {
      this.suivi.erreurSaisie.set('Indiquez le montant du retrait.');
      return;
    }
    this.suivi.envoi.set(true);
    this.service.demanderRetrait(d.compte.id, s.part.associeId, s.type, s.type === 'RETRAIT' ? Number(s.montant) : null,
      s.motif.trim() || null).subscribe({
      next: (r) => {
        this.suivi.envoi.set(false);
        this.saisieRetrait.set(null);
        this.suivi.succes.set(`Demande ${r.numero} enregistree : l'administrateur la valide avec le versement.`);
        this.suivi.ouvrir(d.compte.id);
      },
      error: (e) => this.suivi.echec(e)
    });
  }

  valider(r: RetraitCompte): void {
    this.suivi.erreurSaisie.set(null);
    this.service.formulaireVersement().subscribe({
      next: (f) => {
        this.formulaireVersement.set(f);
        this.saisieVersement.set({ retrait: r, source: 'BANQUE', coffreId: f.coffres.length === 1 ? f.coffres[0].id : null,
          banque: '', reference: '', dateVersement: datesDePeriode('AUJOURDHUI').du });
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  enregistrerVersement(): void {
    const s = this.saisieVersement();
    const d = this.suivi.detail();
    if (!s || !d || this.suivi.envoi()) {
      return;
    }
    if (!s.reference.trim()) {
      this.suivi.erreurSaisie.set('Indiquez la reference du versement (bordereau, virement, recu).');
      return;
    }
    if (s.source === 'COFFRE' && !s.coffreId) {
      this.suivi.erreurSaisie.set("Choisissez le coffre d'ou sortent les especes.");
      return;
    }
    this.suivi.envoi.set(true);
    this.service.validerRetrait(s.retrait.id, { source: s.source, coffreId: s.source === 'COFFRE' ? s.coffreId : null,
      banque: s.banque.trim() || null, reference: s.reference.trim(), dateVersement: s.dateVersement }).subscribe({
      next: (r) => {
        this.suivi.envoi.set(false);
        this.saisieVersement.set(null);
        this.suivi.succes.set(`${r.typeLibelle} ${r.numero} valide : ${(r.montant ?? 0).toLocaleString('fr-FR')} F verses a ${r.associeNom}.`);
        this.suivi.charger();
      },
      error: (e) => this.suivi.echec(e)
    });
  }

  demanderMotif(r: RetraitCompte, action: 'refus' | 'annulation'): void {
    this.suivi.erreurSaisie.set(null);
    this.saisieMotif.set({ retrait: r, action, motif: '' });
  }

  confirmerMotif(): void {
    const s = this.saisieMotif();
    const d = this.suivi.detail();
    if (!s || !d || this.suivi.envoi()) {
      return;
    }
    if (!s.motif.trim()) {
      this.suivi.erreurSaisie.set('Indiquez le motif.');
      return;
    }
    this.suivi.envoi.set(true);
    const appel = s.action === 'refus'
      ? this.service.refuserRetrait(s.retrait.id, s.motif.trim())
      : this.service.annulerRetrait(s.retrait.id, s.motif.trim());
    appel.subscribe({
      next: (r) => {
        this.suivi.envoi.set(false);
        this.saisieMotif.set(null);
        this.suivi.succes.set(`${r.typeLibelle} ${r.numero} ${s.action === 'refus' ? 'refuse' : 'annule'}.`);
        this.suivi.charger();
      },
      error: (e) => this.suivi.echec(e)
    });
  }
}
