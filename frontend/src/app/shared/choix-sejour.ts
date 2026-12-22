import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { NoteDeChambreCaisse } from './note-de-chambre';

/** Choix de la chambre sur laquelle mettre la vente (bloc affiche sous la tuile « Chambre »). */
@Component({
  selector: 'app-choix-sejour',
  imports: [FormsModule],
  template: `
    <div class="bloc-apparition">
      <div class="champ">
        <label for="sejour">Chambre du client</label>
        <select id="sejour" name="sejour" [ngModel]="note.sejourId()" (ngModelChange)="note.sejourId.set($event)">
          <option [ngValue]="null" disabled>Choisir la chambre...</option>
          @for (s of note.sejours(); track s.id) { <option [ngValue]="s.id">Ch. {{ s.chambre }} — {{ s.client }}</option> }
        </select>
        @if (!note.sejours().length) { <small class="aide-credit">Aucun client en séjour en ce moment.</small> }
        @else { <small class="aide-credit">La vente est ajoutée à la note de la chambre, payée au départ.</small> }
      </div>
    </div>
  `
})
export class ChoixSejour {
  readonly note = inject(NoteDeChambreCaisse);
}
