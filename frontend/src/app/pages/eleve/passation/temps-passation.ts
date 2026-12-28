import { Injectable, inject, signal } from '@angular/core';
import { QuestionEleve } from '../../../core/models/examen';
import { CopieOuverte } from './copie-ouverte';
import { EnvoiPassation } from './envoi-passation';
import { RemisePassation } from './remise-passation';
import { ReponsesPassation } from './reponses-passation';
import { SurveillancePassation } from './surveillance-passation';

/** Laisse au surveillant le temps de donner un code de prolongation avant la remise automatique. */
const GRACE_SECONDES = 120;

/** Temps de la copie et de chaque question, mesure sur l'appareil, et delai de grace avant la remise d'office. */
@Injectable()
export class TempsPassation {
  private readonly copie = inject(CopieOuverte);
  private readonly envoi = inject(EnvoiPassation);
  private readonly remise = inject(RemisePassation);
  private readonly reponses = inject(ReponsesPassation);
  private readonly surveillance = inject(SurveillancePassation);

  readonly maintenant = signal(Date.now());
  private tic = 0;
  private dernierPerf = performance.now();
  private dernierDate = Date.now();

  restantMs(): number {
    if (!this.copie.c) {
      return 0;
    }
    // L'heure du telephone peut etre reculee : le temps mesure sur l'appareil depuis le depart l'emporte.
    const estime = Math.max(this.maintenant() + this.copie.c.decalage,
      new Date(this.copie.c.passation.commenceeLe).getTime() + (this.copie.c.ecouleMs ?? 0));
    return new Date(this.copie.c.passation.finPrevue).getTime() - estime;
  }

  graceRestante(): number {
    const g = this.copie.graceJusqua();
    return g === null ? 0 : Math.max(0, Math.ceil((g - this.maintenant()) / 1000));
  }

  chrono(): string {
    const s = Math.max(0, Math.floor(this.restantMs() / 1000));
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    const z = (n: number) => String(n).padStart(2, '0');
    return h ? `${h}:${z(m)}:${z(s % 60)}` : `${z(m)}:${z(s % 60)}`;
  }

  tempsQuestionRestant(q: QuestionEleve): number | null {
    if (!q.dureeSecondes || !this.copie.c) {
      return null;
    }
    return Math.max(0, q.dureeSecondes - (this.copie.c.tempsQuestions[String(q.id)] ?? 0));
  }

  chaqueSeconde(): void {
    this.maintenant.set(Date.now());
    this.tic++;
    const c = this.copie.c;
    const perf = performance.now();
    const date = Date.now();
    // Le plus grand des deux : une horloge reculee ne rend pas de temps, une mise en veille en compte.
    const ecart = Math.max(0, perf - this.dernierPerf, date - this.dernierDate);
    this.dernierPerf = perf;
    this.dernierDate = date;
    if (!c || this.copie.terminee()) {
      return;
    }
    if (!c.remise) {
      c.ecouleMs = (c.ecouleMs ?? 0) + ecart;
    }
    if (c.entree && !c.remise && !c.verrouillee && this.restantMs() <= 0) {
      if (!this.copie.codesPossibles()) {
        // Copie en ligne ordinaire : pas de code de prolongation, remise a la fin du temps.
        this.remise.remettre(true, 'Temps ecoule');
        return;
      }
      if (this.copie.graceJusqua() === null) {
        this.copie.graceJusqua.set(Date.now() + GRACE_SECONDES * 1000);
        this.copie.garder();
      } else if (this.graceRestante() <= 0) {
        this.remise.remettre(true, 'Temps ecoule');
        return;
      }
    } else if (this.copie.graceJusqua() !== null && this.restantMs() > 0) {
      this.copie.graceJusqua.set(null);
    }
    // Temps limite de la question affichee (ecoule seulement quand l'eleve la voit).
    const q = this.copie.question;
    if (q?.dureeSecondes && this.copie.active && !document.hidden && !this.reponses.estClose(q)) {
      const k = String(q.id);
      c.tempsQuestions[k] = (c.tempsQuestions[k] ?? 0) + 1;
      if (c.tempsQuestions[k] >= q.dureeSecondes) {
        c.questionsCloses.push(q.id);
        this.surveillance.incident('TEMPS_QUESTION_ECOULE', `Question ${q.numero}`);
        if (c.position < c.passation.questions.length - 1) {
          c.position++;
        }
      }
      if (this.tic % 5 === 0) {
        this.copie.garder();
      }
    }
    if (this.tic % 5 === 0) {
      if (this.copie.aEnvoyer()) {
        this.envoi.synchroniser();
      } else if (this.tic % 15 === 0 || (c.verrouillee && this.tic % 5 === 0)) {
        this.envoi.lireEtat();
      }
    }
  }
}
