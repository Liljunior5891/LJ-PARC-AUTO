import { Injectable, inject } from '@angular/core';
import { QuestionExamen } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Les questions de l'examen : ordre, images et bonne reponse en clair. */
@Injectable()
export class ListeQuestions {
  private readonly service = inject(ExamenService);
  private readonly examen = inject(ExamenEdite);

  /** Choix en images d'une question, pour les vignettes de la liste. */
  imagesDe(x: QuestionExamen): { id: string; image: string; lettre: string; bonne: boolean }[] {
    return (x.donnees.choix ?? []).flatMap((c, i) => c.image
      ? [{ id: c.id, image: c.image, lettre: String.fromCharCode(65 + i), bonne: (x.donnees.bonnes ?? []).includes(c.id) }] : []);
  }

  deplacerQuestion(i: number, sens: number): void {
    const d = this.examen.detail();
    if (!d) {
      return;
    }
    const ids = d.questions.map((q) => q.id);
    const j = i + sens;
    if (j < 0 || j >= ids.length) {
      return;
    }
    [ids[i], ids[j]] = [ids[j], ids[i]];
    this.service.reordonner(d.resume.id, ids).subscribe({
      next: () => this.examen.charger(d.resume.id),
      error: (e) => this.examen.erreur.set(e?.error?.message ?? 'Deplacement impossible.')
    });
  }

  /** Resume lisible de la bonne reponse, sous l'enonce. */
  resumeReponse(x: QuestionExamen): string {
    const d = x.donnees;
    switch (x.type) {
      case 'QCM_UNIQUE':
      case 'QCM_MULTIPLE':
        return (d.choix ?? []).map((c, i) => ({ c, nom: c.texte || 'Image ' + String.fromCharCode(65 + i) }))
          .filter((x) => (d.bonnes ?? []).includes(x.c.id)).map((x) => x.nom).join(' ; ');
      case 'VRAI_FAUX':
        return d.bonne ? 'Vrai' : 'Faux';
      case 'REPONSE_COURTE':
        return (d.acceptees ?? []).join(' / ');
      case 'NUMERIQUE':
        return `${d.valeur}${d.unite ? ' ' + d.unite : ''}${d.tolerance ? ' (± ' + d.tolerance + ')' : ''}`;
      case 'APPARIEMENT':
        return (d.paires ?? []).map((p) => `${p.gauche} → ${p.droite}`).join(' ; ');
      case 'ORDRE':
        return (d.elements ?? []).map((e) => e.texte).join(' → ');
      case 'TEXTE_A_TROUS':
        return (d.trous ?? []).map((t) => `[${t.id}] ${t.acceptees.join(' / ')}`).join(' ; ');
      case 'REDACTION':
        return d.motsMax ? `${d.motsMax} mots au plus · correction a la main` : 'Correction a la main';
      case 'FICHIER':
        return (d.extensions?.length ? d.extensions.join(', ') : 'Tout fichier') + ' · correction a la main';
    }
  }
}
