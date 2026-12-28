import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExamenResume, StatutExamen } from '../../../core/models/examen';
import { DemandeConfirmation, OperationService } from '../../../core/operation/operation.service';
import { ExamenService } from '../../../core/services/examen.service';
import { ExamenEdite } from './examen-edite';

/** Publication, cloture et reouverture de l'examen, avec ce que cela change pour les eleves. */
@Injectable()
export class PublicationExamen {
  private readonly service = inject(ExamenService);
  private readonly operation = inject(OperationService);
  private readonly examen = inject(ExamenEdite);

  async changerStatut(statut: StatutExamen): Promise<void> {
    const d = this.examen.detail();
    if (!d) {
      return;
    }
    const absents = statut === 'CLOS' ? await this.absents(d.resume.id) : 0;
    if (!(await this.operation.confirmer(this.demandeStatut(d.resume, statut, absents)))) {
      return;
    }
    this.examen.erreur.set(null);
    this.service.changerStatut(d.resume.id, statut).subscribe({
      next: (r) => {
        this.examen.appliquer(r);
        this.examen.succes.set(statut === 'PUBLIE' ? 'Examen publie : les eleves des classes choisies le voient dans leur espace.'
          : statut === 'CLOS' ? 'Examen clos : plus aucune copie ne peut commencer.' : 'Examen remis en brouillon.');
      },
      error: (e) => this.examen.erreur.set(e?.error?.message ?? 'Changement impossible.')
    });
  }

  /** Confirmation qui dit ce que le changement d'etat fait aux eleves. */
  private demandeStatut(r: ExamenResume, statut: StatutExamen, absents: number): DemandeConfirmation {
    const classes = r.classes.map((c) => c.nom).join(', ') || 'les candidats inscrits';
    const quand = (iso: string) => new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
    if (statut === 'PUBLIE' && r.statut === 'CLOS') {
      return { titre: "Rouvrir l'examen ?", libelleAction: 'Rouvrir',
        message: `Les eleves de ${classes} qui n'ont pas compose pourront de nouveau commencer, jusqu'au ${quand(r.fin)}.` };
    }
    if (statut === 'PUBLIE') {
      return { titre: "Publier l'examen ?", libelleAction: 'Publier',
        message: `${r.titre} (${r.questions} question(s), ${r.totalPoints} points) apparaitra dans l'espace des eleves de ${classes}, `
          + `qui pourront le commencer du ${quand(r.debut)} au ${quand(r.fin)}. Les questions ne changent plus des qu'un eleve a commence.` };
    }
    if (statut === 'CLOS') {
      return { titre: "Clore l'examen ?", libelleAction: 'Clore', danger: absents > 0,
        message: 'Plus aucun eleve ne pourra commencer, meme avant la fermeture prevue. Ceux qui composent deja finissent normalement.'
          + (absents > 0 ? ` ${absents} eleve(s) n'ont pas encore commence et seront comptes absents.` : '') };
    }
    return { titre: "Remettre l'examen en brouillon ?", libelleAction: 'Remettre en brouillon',
      message: "Il disparait de l'espace des eleves jusqu'a sa prochaine publication." };
  }

  /** Eleves attendus qui n'ont pas encore commence (0 si le suivi ne repond pas). */
  private async absents(examenId: number): Promise<number> {
    try {
      const s = await firstValueFrom(this.service.suivi(examenId));
      return Math.max(0, s.attendus - s.commences);
    } catch {
      return 0;
    }
  }
}
