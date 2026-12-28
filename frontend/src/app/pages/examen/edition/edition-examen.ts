import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { LIBELLES_PHASE, LIBELLES_REACTION, LIBELLES_TYPE_EXAMEN, ReactionSortie, TYPES_QUESTION, TypeExamen, libelleTypeQuestion } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { IconeTrait } from '../../../shared/icone-trait';
import { Modale } from '../../../shared/modale';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { ExamenEdite } from './examen-edite';
import { ImportQuestions } from './import-questions';
import { ListeQuestions } from './liste-questions';
import { MediasQuestion } from './medias-question';
import { PublicationExamen } from './publication-examen';
import { SaisieQuestion } from './saisie-question';
import { SuppressionExamen } from './suppression-examen';

/**
 * Creation et modification d'un examen : reglages (fenetre, duree, bareme,
 * surveillance), questions de tous types et medias, publication.
 */
@Component({
  selector: 'app-edition-examen',
  imports: [SaisieNombre, FormsModule, RouterLink, Modale, IconeTrait],
  providers: [ExamenEdite, ImportQuestions, ListeQuestions, MediasQuestion, PublicationExamen, SaisieQuestion, SuppressionExamen],
  templateUrl: './edition-examen.html',
  styleUrl: './edition-examen.scss'
})
export class EditionExamen implements OnInit {
  private readonly service = inject(ExamenService);
  readonly peutCorriger = inject(AuthService).aRole('ADMIN', 'PROF', 'CORRECTEUR');
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly examen = inject(ExamenEdite);
  readonly importation = inject(ImportQuestions);
  readonly liste = inject(ListeQuestions);
  readonly illustrations = inject(MediasQuestion);
  readonly publication = inject(PublicationExamen);
  readonly saisie = inject(SaisieQuestion);
  readonly suppression = inject(SuppressionExamen);

  readonly typesQuestion = TYPES_QUESTION;
  readonly libellesType = LIBELLES_TYPE_EXAMEN;
  readonly libellesPhase = LIBELLES_PHASE;
  readonly libellesReaction = LIBELLES_REACTION;
  readonly reactions: ReactionSortie[] = ['AVERTIR', 'VERROUILLER', 'SOUMETTRE'];
  readonly typesExamen: TypeExamen[] = ['DEVOIR', 'EXAMEN', 'ENTRAINEMENT', 'CONCOURS'];
  readonly libelleTypeQuestion = libelleTypeQuestion;

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id && id !== 'nouveau') {
      this.examen.charger(Number(id));
    } else {
      const etab = this.service.etablissementCourant();
      if (!etab) {
        this.router.navigate(['/examen/examens']);
        return;
      }
      this.examen.f = this.examen.vide(etab);
      this.examen.chargerStructure(etab);
    }
  }
}
