import { Injectable, inject, signal } from '@angular/core';
import { ResumeCompte } from '../../../core/models/comptes-speciaux';
import { ComptesSpeciauxService } from '../../../core/services/comptes-speciaux.service';
import { SuiviComptes } from './suivi-comptes';

interface SaisieCompte { id: number | null; nom: string; note: string; }

/** Le nom, la note et l'ouverture d'un compte. */
@Injectable()
export class FicheCompte {
  private readonly service = inject(ComptesSpeciauxService);
  private readonly suivi = inject(SuiviComptes);

  readonly saisieCompte = signal<SaisieCompte | null>(null);

  renommer(c: ResumeCompte): void {
    this.suivi.erreurSaisie.set(null);
    this.saisieCompte.set({ id: c.id, nom: c.nom, note: c.note ?? '' });
  }

  enregistrerCompte(): void {
    const s = this.saisieCompte();
    if (!s || this.suivi.envoi()) {
      return;
    }
    if (!s.nom.trim()) {
      this.suivi.erreurSaisie.set('Donnez un nom au compte, par exemple celui de la categorie financee.');
      return;
    }
    this.suivi.envoi.set(true);
    const appel = s.id
      ? this.service.modifier(s.id, s.nom.trim(), s.note.trim() || null)
      : this.service.creer(s.nom.trim(), s.note.trim() || null);
    appel.subscribe({
      next: (c) => {
        this.suivi.envoi.set(false);
        this.saisieCompte.set(null);
        this.suivi.succes.set(s.id ? `Compte ${c.nom} modifie.` : `Compte ${c.nom} cree : ajoutez ses produits et ses financeurs.`);
        this.suivi.charger();
        if (!s.id) {
          this.suivi.ouvrir(c.id);
        }
      },
      error: (e) => this.suivi.echec(e)
    });
  }

  activer(c: ResumeCompte, actif: boolean): void {
    this.service.activer(c.id, actif).subscribe({
      next: () => {
        this.suivi.succes.set(actif ? `Compte ${c.nom} rouvert.` : `Compte ${c.nom} ferme.`);
        this.suivi.charger();
      },
      error: (e) => this.suivi.erreur.set(e?.error?.message ?? 'Operation impossible.')
    });
  }
}
