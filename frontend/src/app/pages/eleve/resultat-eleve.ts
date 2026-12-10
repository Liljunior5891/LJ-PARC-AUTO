import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ResultatEleve as Resultat, libelleTypeQuestion } from '../../core/models/examen';
import { EspaceEleveService } from '../../core/services/espace-eleve.service';
import { telecharger } from '../../core/services/examen.service';

/**
 * Copie corrigee de l'eleve, une fois les notes publiees : note, moyenne de
 * l'examen, points et commentaire par question ; le corrige si le prof l'a permis.
 */
@Component({
  selector: 'app-resultat-eleve',
  imports: [RouterLink, DatePipe, DecimalPipe],
  templateUrl: './resultat-eleve.html',
  styleUrls: ['./_eleve.scss', './resultat-eleve.scss']
})
export class ResultatEleve implements OnInit {
  readonly service = inject(EspaceEleveService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly resultat = signal<Resultat | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly libelleType = libelleTypeQuestion;

  ngOnInit(): void {
    if (!this.service.jeton) {
      this.router.navigate(['/eleve'], { replaceUrl: true });
      return;
    }
    this.service.resultat(Number(this.route.snapshot.paramMap.get('copieId'))).subscribe({
      next: (r) => this.resultat.set(r),
      error: (e) => {
        if (e?.status === 401) {
          this.service.oublierSession();
          this.router.navigate(['/eleve'], { replaceUrl: true });
        } else {
          this.erreur.set(e?.error?.message ?? 'Resultat indisponible.');
        }
      }
    });
  }

  copie(): void {
    const r = this.resultat();
    if (r) {
      this.service.copiePdf(r.copieId).subscribe({
        next: (b) => telecharger(b, ('copie-' + r.titre + '.pdf').split(' ').join('-')),
        error: (err) => this.erreur.set(err?.error?.message ?? 'Copie indisponible pour le moment.')
      });
    }
  }

  certificat(): void {
    const r = this.resultat();
    if (!r) {
      return;
    }
    this.service.certificatPdf(r.copieId).subscribe({
      next: (b) => telecharger(b, `certificat-${r.titre}.pdf`.replace(/\s+/g, '-')),
      error: () => this.erreur.set('Certificat indisponible pour le moment.')
    });
  }

  /** Classe de couleur d'une question : tout juste, en partie, ou faux. */
  etat(points: number, max: number): string {
    if (!max) {
      return '';
    }
    return points >= max ? 'juste' : points > 0 ? 'partiel' : 'faux';
  }
}
