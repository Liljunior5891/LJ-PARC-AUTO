import { Component, OnInit, inject, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Etablissement } from '../../core/models/examen';
import { ExamenService } from '../../core/services/examen.service';

/**
 * Choix de l'etablissement, en tete des ecrans de Nova Examen. Le choix est
 * garde d'un ecran a l'autre ; avec un seul etablissement, rien n'est a choisir.
 */
@Component({
  selector: 'app-selecteur-etablissement',
  imports: [FormsModule],
  template: `
    @if (etablissements().length > 1) {
      <label class="selecteur">
        <span>Etablissement</span>
        <select [ngModel]="service.etablissementCourant()" (ngModelChange)="choisir($event)" aria-label="Etablissement">
          @for (e of etablissements(); track e.id) {
            <option [ngValue]="e.id">{{ e.nom }}</option>
          }
        </select>
      </label>
    }
  `,
  styles: [`
    .selecteur { display: inline-flex; align-items: center; gap: .5rem; font-size: .8rem; color: var(--couleur-texte-doux); }
    .selecteur select { min-width: 220px; }
  `]
})
export class SelecteurEtablissement implements OnInit {
  readonly service = inject(ExamenService);
  readonly etablissements = signal<Etablissement[]>([]);
  /** Emis au chargement puis a chaque changement ; null s'il n'y a aucun etablissement. */
  readonly change = output<Etablissement | null>();

  ngOnInit(): void {
    this.recharger();
  }

  recharger(): void {
    this.service.etablissements().subscribe({
      next: (liste) => {
        this.etablissements.set(liste);
        const courant = liste.find((e) => e.id === this.service.etablissementCourant()) ?? liste.find((e) => e.actif) ?? liste[0];
        this.service.choisirEtablissement(courant?.id ?? null);
        this.change.emit(courant ?? null);
      }
    });
  }

  choisir(id: number): void {
    this.service.choisirEtablissement(id);
    this.change.emit(this.etablissements().find((e) => e.id === id) ?? null);
  }
}
