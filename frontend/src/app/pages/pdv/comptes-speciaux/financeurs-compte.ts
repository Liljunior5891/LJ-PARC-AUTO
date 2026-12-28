import { Injectable, computed, inject, signal } from '@angular/core';
import { DetailCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { ProduitsCompte } from './produits-compte';
import { SuiviComptes } from './suivi-comptes';

export interface LigneFinanceur { associeId: number | null; taux: number | null; tauxMarge: number | null; }

interface SaisieFinanceurs { lignes: LigneFinanceur[]; marges: boolean; margeDifferente: boolean; }

/** Les financeurs d'un compte : taux de financement et parts de marge. */
@Injectable()
export class FinanceursCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly produits = inject(ProduitsCompte);
  private readonly suivi = inject(SuiviComptes);

  readonly saisieFinanceurs = signal<SaisieFinanceurs | null>(null);

  /** Taux restant a l'entreprise dans la fenetre des financeurs. */
  readonly tauxEntreprise = computed(() => {
    const s = this.saisieFinanceurs();
    return s ? this.tauxRestant(s.lignes) : 0;
  });

  tauxRestant(lignes: LigneFinanceur[]): number {
    return Math.round((100 - lignes.reduce((t, l) => t + (Number(l.taux) || 0), 0)) * 100) / 100;
  }

  /** Part de marge de la ligne : son taux de financement, sauf part differente saisie. */
  marge(l: LigneFinanceur, differente: boolean): number | null {
    return differente && l.tauxMarge !== null && l.tauxMarge !== undefined && `${l.tauxMarge}` !== '' ? Number(l.tauxMarge) : null;
  }

  margesValides(lignes: LigneFinanceur[], differente: boolean): boolean {
    const total = lignes.reduce((t, l) => t + (this.marge(l, differente) ?? (Number(l.taux) || 0)), 0);
    return total <= 100.0001;
  }

  modifierFinanceurs(d: DetailCompte): void {
    this.suivi.erreurSaisie.set(null);
    this.service.formulaire(d.compte.id).subscribe({
      next: (f) => {
        this.produits.formulaire.set(f);
        const lignes: LigneFinanceur[] = d.compte.financeurs.map((x) => ({ associeId: x.associeId, taux: x.tauxFinancement, tauxMarge: null }));
        this.saisieFinanceurs.set({ lignes: lignes.length ? lignes : [{ associeId: null, taux: null, tauxMarge: null }],
          marges: true, margeDifferente: false });
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Ouverture du formulaire impossible.')
    });
  }

  ajouterFinanceur(s: SaisieFinanceurs): void {
    s.lignes = [...s.lignes, { associeId: null, taux: null, tauxMarge: null }];
    this.saisieFinanceurs.set({ ...s });
  }

  retirerFinanceur(s: SaisieFinanceurs, index: number): void {
    s.lignes = s.lignes.filter((_, i) => i !== index);
    this.saisieFinanceurs.set({ ...s });
  }

  rafraichirTaux(): void {
    const s = this.saisieFinanceurs();
    if (s) {
      this.saisieFinanceurs.set({ ...s });
    }
  }

  enregistrerFinanceurs(): void {
    const s = this.saisieFinanceurs();
    const d = this.suivi.detail();
    if (!s || !d || this.suivi.envoi()) {
      return;
    }
    const lignes = s.lignes.filter((l) => l.associeId !== null || l.taux !== null);
    if (lignes.some((l) => l.associeId === null || !(Number(l.taux) > 0))) {
      this.suivi.erreurSaisie.set('Chaque ligne demande un associe et un taux de financement.');
      return;
    }
    if (this.tauxEntreprise() < 0) {
      this.suivi.erreurSaisie.set('Les taux de financement depassent 100 %.');
      return;
    }
    if (s.marges && !this.margesValides(lignes, s.margeDifferente)) {
      this.suivi.erreurSaisie.set('Les parts de marge depassent 100 %.');
      return;
    }
    this.suivi.envoi.set(true);
    this.service.financeurs(d.compte.id, lignes.map((l) => ({ associeId: l.associeId!, tauxFinancement: Number(l.taux),
      tauxMarge: this.marge(l, s.margeDifferente) })), s.marges).subscribe({
      next: (nouveau) => {
        this.suivi.envoi.set(false);
        this.saisieFinanceurs.set(null);
        this.suivi.detail.set(nouveau);
        this.suivi.succes.set(s.marges ? 'Financeurs et parts de marge enregistres.' : 'Financeurs enregistres.');
        this.suivi.charger();
      },
      error: (e) => this.suivi.echec(e)
    });
  }
}
