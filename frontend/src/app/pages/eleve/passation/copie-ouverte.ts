import { Injectable, inject, signal } from '@angular/core';
import { Passation, QuestionEleve } from '../../../core/models/examen';
import { CopieLocale, EspaceEleveService } from '../../../core/services/espace-eleve.service';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';

/** Copie de l'eleve gardee sur l'appareil, et ce que l'ecran en dit : en ligne, terminee, bloquee, en erreur. */
@Injectable()
export class CopieOuverte {
  private readonly service = inject(EspaceEleveService);
  private readonly horsLigne = inject(ExamenHorsLigneService);

  /** Copie gardee sur l'appareil ; modifiee sur place puis enregistree par {@link garder}. */
  c: CopieLocale | null = null;

  readonly enLigne = signal(navigator.onLine);
  readonly erreur = signal<string | null>(null);
  readonly avertissement = signal<string | null>(null);
  readonly terminee = signal<{ tardive: boolean } | null>(null);
  readonly sessionExpiree = signal(false);
  copieId = 0;

  /** Temps ecoule : la remise part apres le delai de grace, sauf code de prolongation. */
  readonly graceJusqua = signal<number | null>(null);

  get p(): Passation | null {
    return this.c?.passation ?? null;
  }

  get question(): QuestionEleve | null {
    return this.p?.questions[this.c!.position] ?? null;
  }

  /** La copie accepte des reponses : entree, ni bloquee, ni remise, ni terminee. */
  get active(): boolean {
    return !!this.c && this.c.entree && !this.c.verrouillee && !this.c.remise && !this.terminee() && this.graceJusqua() === null;
  }

  aEnvoyer(): boolean {
    return !!this.c && (Object.values(this.c.reponses).some((r) => !r.envoyee) || this.c.incidents.some((i) => !i.envoye)
      || !!this.c.remise || (this.c.prolongations ?? []).some((x) => !x.envoye) || this.copieId < 0);
  }

  /** Codes du surveillant : copie commencee sans reseau, ou passee sur un kit de salle. */
  codesPossibles(): boolean {
    return !!this.c?.horsLigne || !!this.c?.passation.codesProlongation;
  }

  terminer(tardive: boolean): void {
    this.terminee.set({ tardive });
    this.service.effacerCopie(this.copieId);
    if (this.c) {
      void this.horsLigne.oublier(this.c.passation.examenId).catch(() => undefined);
    }
  }

  garder(): void {
    if (this.c) {
      this.service.ecrireCopie(this.c);
    }
  }
}
