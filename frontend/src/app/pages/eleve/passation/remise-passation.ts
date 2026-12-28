import { Injectable, inject, signal } from '@angular/core';
import { EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { telecharger } from '../../../core/services/examen.service';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';

/** Remise de la copie, demandee par l'eleve ou d'office, avec son recu signe hors ligne, et export en fichier. */
@Injectable()
export class RemisePassation {
  private readonly service = inject(EspaceEleveService);
  private readonly horsLigne = inject(ExamenHorsLigneService);
  private readonly copie = inject(CopieOuverte);
  private readonly envoi = inject(EnvoiPassation);

  readonly confirmation = signal(false);

  demanderRemise(): void {
    this.confirmation.set(true);
  }

  remettre(auto: boolean, motif?: string): void {
    if (!this.copie.c || this.copie.c.remise) {
      return;
    }
    this.confirmation.set(false);
    this.copie.graceJusqua.set(null);
    this.copie.c.remise = { auto, motif };
    this.copie.garder();
    const h = this.copie.c.horsLigne;
    if (h) {
      // Recu signe avec le secret de l'eleve : il prouve la remise meme si l'envoi part plus tard.
      const n = Object.keys(this.copie.c.reponses).length;
      this.horsLigne.recu(h.secret, `recu:${h.examenId}:${n}:${new Date(Date.now() + this.copie.c.decalage).toISOString().slice(0, 16)}`)
        .then((r) => {
          this.copie.c!.recu = r;
          this.copie.garder();
          this.envoi.synchroniser();
        }).catch(() => this.envoi.synchroniser());
      return;
    }
    this.envoi.synchroniser();
  }

  /** Copie exportee en fichier : le surveillant l'importe si l'appareil ne retrouve pas internet. */
  async exporter(): Promise<void> {
    const c = this.copie.c;
    const h = c?.horsLigne;
    const eleveId = this.service.profil()?.id;
    if (!c || !h || !eleveId) {
      return;
    }
    const lot = this.envoi.lot();
    // Le fichier porte toute la copie : rien n'a peut-etre jamais ete envoye.
    const fichier = {
      examenId: h.examenId, eleveId, demarrage: { commenceeLe: h.commenceeLe, preuve: h.preuve, code: h.codeAcces },
      lot: { ...lot, reponses: Object.entries(c.reponses).map(([id, r]) => ({ questionId: Number(id), valeur: r.valeur, reponduLe: r.reponduLe })),
        prolongations: (c.prolongations ?? []).map((x) => x.code), recu: c.recu }
    };
    const nom = `copie-${c.passation.matricule}-${h.examenId}.nova.json`.replace(/[^\w.-]/g, '_');
    telecharger(new Blob([JSON.stringify(fichier)], { type: 'application/json' }), nom);
  }
}
