import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { StatistiquesExamen, libelleTypeQuestion } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { IconeTrait } from '../../../shared/icone-trait';

/** Statistiques d'un examen : repartition des notes, classes, reussite par question. */
@Component({
  selector: 'app-statistiques-examen',
  imports: [IconeTrait, RouterLink, DecimalPipe],
  templateUrl: './statistiques-examen.html',
  styleUrl: './statistiques-examen.scss'
})
export class StatistiquesExamenPage implements OnInit {
  private readonly service = inject(ExamenService);
  private readonly route = inject(ActivatedRoute);

  readonly id = Number(this.route.snapshot.paramMap.get('id'));
  readonly stats = signal<StatistiquesExamen | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly libelleType = libelleTypeQuestion;

  /** Plus grande tranche : base de la hauteur des barres. */
  readonly maxTranche = computed(() => Math.max(1, ...(this.stats()?.repartition ?? []).map((t) => t.nombre)));

  ngOnInit(): void {
    this.service.statistiques(this.id).subscribe({
      next: (s) => this.stats.set(s),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  maxChoix(choix: { nombre: number }[]): number {
    return Math.max(1, ...choix.map((c) => c.nombre));
  }

  /** Question difficile : moins d'un tiers de reussite complete. */
  difficile(reussite: number, corrigees: number): boolean {
    return corrigees > 0 && reussite < 34;
  }
}
