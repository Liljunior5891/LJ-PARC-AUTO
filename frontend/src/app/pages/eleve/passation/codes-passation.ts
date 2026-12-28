import { Injectable, inject, signal } from '@angular/core';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';

/** Codes de prolongation donnes par le surveillant. */
@Injectable()
export class CodesPassation {
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);
  private readonly envoi = inject(EnvoiPassation);

  readonly saisieCode = signal(false);
  readonly messageCode = signal<string | null>(null);
  codeProlongation = '';

  ouvrirSaisieCode(): void {
    this.codeProlongation = '';
    this.messageCode.set(null);
    this.saisieCode.set(true);
  }

  /** Code de prolongation : reconnu sur l'appareil pour une copie hors ligne, sinon verifie par le serveur. */
  async appliquerCode(): Promise<void> {
    const c = this.copie.c;
    const code = this.codeProlongation.toUpperCase().replace(/[^A-Z0-9]/g, '');
    if (!c || c.remise || !code) {
      return;
    }
    c.prolongations ??= [];
    if (c.prolongations.some((x) => x.code === code)) {
      this.messageCode.set('Ce code a deja ete utilise sur cette copie.');
      return;
    }
    const h = c.horsLigne;
    if (h) {
      this.messageCode.set('Verification du code...');
      const minutes = await this.horsLigne.prolongation(h.sel, h.iterations, h.empreintes, code);
      if (minutes === null) {
        this.messageCode.set('Code incorrect : verifiez-le aupres du surveillant.');
        return;
      }
      // Meme plafond que le serveur : 60 minutes rendues par copie.
      const deja = c.prolongations.reduce((t, x) => t + (x.minutes ?? 0), 0);
      if (deja + minutes > 60) {
        this.messageCode.set('60 minutes ont deja ete rendues sur cette copie : voyez le surveillant.');
        return;
      }
      c.prolongations.push({ code, minutes, envoye: false });
      c.passation.finPrevue = new Date(new Date(c.passation.finPrevue).getTime() + minutes * 60000).toISOString();
      this.messageCode.set(null);
      this.saisieCode.set(false);
      this.copie.graceJusqua.set(null);
      this.copie.avertissement.set(`${minutes} minutes ajoutees par le surveillant.`);
    } else {
      if (!this.copie.enLigne()) {
        this.messageCode.set('Sans connexion, ce code ne peut pas etre verifie sur cet appareil : reessayez au retour du reseau.');
        return;
      }
      c.prolongations.push({ code, minutes: null, envoye: false });
      this.messageCode.set(null);
      this.saisieCode.set(false);
      this.copie.avertissement.set('Code envoye : le temps sera ajoute s\'il est valide.');
    }
    this.copie.garder();
    this.envoi.synchroniser();
  }
}
