import { Injectable, inject, signal } from '@angular/core';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';
import { RemisePassation } from './remise-passation';

/** Sorties de l'examen et gestes interdits : notes au journal de la copie, comptes et sanctionnes. */
@Injectable()
export class SurveillancePassation {
  private readonly copie = inject(CopieOuverte);
  private readonly envoi = inject(EnvoiPassation);
  private readonly remise = inject(RemisePassation);

  readonly horsPleinEcran = signal(false);
  private sortieEnCours = false;
  private dernierRaccourci = 0;
  readonly pleinEcranPossible = !!document.fullscreenEnabled;

  revenirPleinEcran(): void {
    document.documentElement.requestFullscreen().then(() => this.horsPleinEcran.set(false)).catch(() => undefined);
  }

  incident(type: string, detail?: string): void {
    if (!this.copie.c || !this.copie.c.entree || this.copie.terminee()) {
      return;
    }
    this.copie.c.incidents.push({
      cle: `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`,
      type, survenuLe: new Date(Date.now() + this.copie.c.decalage).toISOString(), detail, envoye: false
    });
    this.copie.garder();
    this.envoi.prevoirSynchro();
  }

  /** Sortie de l'examen : notee, comptee, et sanctionnee selon les reglages au-dela de la limite. */
  private sortie(type: 'SORTIE_ECRAN' | 'SORTIE_PLEIN_ECRAN', detail: string): void {
    if (!this.copie.c || !this.copie.active || !this.copie.p) {
      return;
    }
    this.incident(type, detail);
    if (this.copie.p.type === 'ENTRAINEMENT') {
      return;
    }
    this.copie.c.sorties++;
    const tolerees = this.copie.p.sortiesTolerees;
    if (this.copie.c.sorties > tolerees) {
      if (this.copie.p.reactionSortie === 'VERROUILLER') {
        this.copie.c.verrouillee = true;
      } else if (this.copie.p.reactionSortie === 'SOUMETTRE') {
        this.remise.remettre(true, 'Sorties de l\'examen au-dela de la limite');
      } else {
        this.copie.avertissement.set(`Sortie n°${this.copie.c.sorties} notee : vous avez depasse les ${tolerees} sorties tolerees.`);
      }
    } else {
      this.copie.avertissement.set(`Attention : vous avez quitte l'examen (${this.copie.c.sorties} sur ${tolerees} tolerees). Chaque sortie est notee.`);
    }
    this.copie.garder();
    this.envoi.synchroniser();
  }

  surVisibilite(): void {
    if (document.hidden) {
      if (!this.sortieEnCours) {
        this.sortieEnCours = true;
        this.sortie('SORTIE_ECRAN', 'Onglet ou application quittee');
      }
    } else if (this.sortieEnCours) {
      this.sortieEnCours = false;
      this.incident('RETOUR');
    }
  }

  surPerteFocus(): void {
    // Une autre fenetre prend la main sans que l'onglet soit masque (fenetre flottante, autre ecran).
    setTimeout(() => {
      if (!document.hidden && !document.hasFocus() && !this.sortieEnCours) {
        this.sortieEnCours = true;
        this.sortie('SORTIE_ECRAN', 'Fenetre quittee');
      }
    }, 400);
  }

  surFocus(): void {
    if (this.sortieEnCours && !document.hidden) {
      this.sortieEnCours = false;
      this.incident('RETOUR');
    }
  }

  surPleinEcran(): void {
    if (!this.copie.p?.pleinEcran || !this.pleinEcranPossible) {
      return;
    }
    if (!document.fullscreenElement && this.copie.active) {
      this.horsPleinEcran.set(true);
      this.sortie('SORTIE_PLEIN_ECRAN', 'Plein ecran quitte');
    } else if (document.fullscreenElement) {
      this.horsPleinEcran.set(false);
    }
  }

  surCopie(e: ClipboardEvent): void {
    if (this.copie.p?.bloquerCopier && this.copie.active) {
      e.preventDefault();
      this.incident('COPIER');
    }
  }

  surCollage(e: ClipboardEvent): void {
    if (this.copie.p?.bloquerCopier && this.copie.active) {
      e.preventDefault();
      this.incident('COLLER');
      this.copie.avertissement.set('Le copier-coller est desactive pendant l\'examen.');
    }
  }

  surClicDroit(e: MouseEvent): void {
    if (this.copie.p?.bloquerCopier && this.copie.active) {
      e.preventDefault();
      this.incident('CLIC_DROIT');
    }
  }

  surTouche(e: KeyboardEvent): void {
    if (!this.copie.p?.bloquerCopier || !this.copie.active) {
      return;
    }
    const k = e.key.toLowerCase();
    const ctrl = e.ctrlKey || e.metaKey;
    const interdit = (ctrl && ['c', 'v', 'x', 'a', 'p', 's', 'u'].includes(k)) || k === 'f12'
      || (ctrl && e.shiftKey && ['i', 'j', 'c'].includes(k));
    if (interdit) {
      e.preventDefault();
      if (Date.now() - this.dernierRaccourci > 3000) {
        this.dernierRaccourci = Date.now();
        this.incident(k === 'f12' || e.shiftKey ? 'OUTILS_DEVELOPPEUR' : 'RACCOURCI', e.key);
      }
    }
  }

  surToucheRelachee(e: KeyboardEvent): void {
    if (e.key === 'PrintScreen' && this.copie.active) {
      this.incident('RACCOURCI', 'Impression ecran');
      navigator.clipboard?.writeText('').catch(() => undefined);
    }
  }

  surImpression(): void {
    if (this.copie.active) {
      this.incident('IMPRESSION');
    }
  }
}
