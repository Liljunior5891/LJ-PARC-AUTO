import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { BulletinClasse, Classe, Etablissement, Periode, StructureEtablissement } from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { SelecteurEtablissement } from '../selecteur-etablissement';
import { IconeTrait } from '../../../shared/icone-trait';

/**
 * Bulletins de notes : moyennes par matiere (notes publiees ramenees sur 20,
 * ponderees par le coefficient de chaque examen), moyenne generale ponderee par
 * les coefficients des matieres, rang dans la classe ; PDF par classe ou par eleve.
 */
@Component({
  selector: 'app-bulletins-examen',
  imports: [IconeTrait, FormsModule, DecimalPipe, SelecteurEtablissement],
  templateUrl: './bulletins-examen.html',
  styleUrl: './bulletins-examen.scss'
})
export class BulletinsExamen {
  private readonly service = inject(ExamenService);

  readonly structure = signal<StructureEtablissement | null>(null);
  readonly bulletin = signal<BulletinClasse | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly enCours = signal(false);
  classeId: number | null = null;
  periodeId: number | null = null;

  readonly classes = computed<Classe[]>(() => (this.structure()?.classes ?? []).filter((c) => c.actif !== false));

  periodes(): Periode[] {
    const c = this.classes().find((x) => x.id === this.classeId);
    return this.structure()?.annees.find((a) => a.id === c?.anneeId)?.periodes ?? [];
  }

  changer(e: Etablissement | null): void {
    this.structure.set(null);
    this.bulletin.set(null);
    this.classeId = null;
    this.periodeId = null;
    if (!e) {
      return;
    }
    this.service.structure(e.id).subscribe({
      next: (s) => {
        this.structure.set(s);
        const courante = s.annees.find((a) => a.courante);
        const premiere = this.classes().find((c) => !courante || c.anneeId === courante.id);
        if (premiere) {
          this.classeId = premiere.id;
          this.periodeId = this.periodes()[0]?.id ?? null;
          this.charger();
        }
      },
      error: (err) => this.erreur.set(err?.error?.message ?? 'Chargement impossible.')
    });
  }

  changerClasse(): void {
    if (!this.periodes().some((p) => p.id === this.periodeId)) {
      this.periodeId = this.periodes()[0]?.id ?? null;
    }
    this.charger();
  }

  charger(): void {
    if (!this.classeId) {
      return;
    }
    this.enCours.set(true);
    this.service.bulletin(this.classeId, this.periodeId).subscribe({
      next: (b) => {
        this.enCours.set(false);
        this.erreur.set(null);
        this.bulletin.set(b);
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Chargement impossible.');
      }
    });
  }

  pdf(eleveId?: number, matricule?: string): void {
    const b = this.bulletin();
    if (!b) {
      return;
    }
    this.service.bulletinPdf(b.classeId, this.periodeId, eleveId).subscribe({
      next: (f) => telecharger(f, `bulletin-${b.classe}-${b.periode}${matricule ? '-' + matricule : ''}.pdf`.replace(/\s+/g, '-')),
      error: () => this.erreur.set('Generation du PDF impossible.')
    });
  }
}
