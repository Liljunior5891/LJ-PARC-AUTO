import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { ReglagesPaie as Reglages } from '../../../core/models/paie';
import { PaieService } from '../../../core/services/paie.service';
import { ChampMontant } from '../../../shared/champ-montant';

/** Cotisations sociales, bareme de l'IRPP et calcul des retenues ; modifiables par l'administrateur. */
@Component({
  selector: 'app-reglages-paie',
  imports: [FormsModule, ChampMontant],
  templateUrl: './reglages-paie.html',
  styleUrl: './reglages-paie.scss'
})
export class ReglagesPaie implements OnInit {
  private readonly service = inject(PaieService);
  readonly estAdmin = inject(AuthService).aRole('ADMIN');

  readonly r = signal<Reglages | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);

  ngOnInit(): void {
    this.service.reglages().subscribe({
      next: (r) => this.r.set(r),
      error: () => this.erreur.set('Chargement des reglages impossible.')
    });
  }

  ajouterCotisation(r: Reglages): void {
    r.cotisations = [...r.cotisations, { libelle: '', tauxSalarie: 0, tauxEmployeur: 0, plafond: null }];
  }

  ajouterTranche(r: Reglages): void {
    const dernier = r.tranches.at(-1);
    r.tranches = [...r.tranches, { seuil: (dernier?.seuil ?? 0) + 1_000_000, taux: dernier?.taux ?? 0 }];
  }

  /** Haut de la tranche : seuil de la suivante. */
  jusqua(r: Reglages, i: number): number | null {
    return r.tranches[i + 1]?.seuil ?? null;
  }

  enregistrer(r: Reglages): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    const corps = {
      ...r,
      cotisations: r.cotisations.filter((c) => c.libelle.trim()),
      tranches: [...r.tranches].sort((a, b) => a.seuil - b.seuil)
    };
    this.service.enregistrerReglages(corps).subscribe({
      next: (x) => {
        this.enCours.set(false);
        this.r.set(x);
        this.succes.set('Reglages enregistres. Ils s\'appliquent aux prochains bulletins prepares ou recalcules.');
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }
}
