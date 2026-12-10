import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { ChampMontant } from './champ-montant';
import { VALIDATION_FORMULAIRE } from './validation-formulaire';

@Component({
  imports: [FormsModule, ChampMontant, ...VALIDATION_FORMULAIRE],
  template: `
    <form appValider (valider)="envois = envois + 1">
      <div class="champ">
        <label for="montant">Montant</label>
        <input id="montant" name="montant" appMontant min="1" required [(ngModel)]="montant" />
      </div>
      <div class="champ">
        <label for="motif">Motif</label>
        <input id="motif" name="motif" required [(ngModel)]="motif" />
      </div>
      <div class="champ">
        <label for="compte">Compte</label>
        <select id="compte" name="compte" [required]="avecCompte" [(ngModel)]="compte">
          <option [ngValue]="null">—</option>
          <option [ngValue]="1">Caisse</option>
        </select>
      </div>
      <div class="actions-formulaire"><button type="submit">Enregistrer</button></div>
    </form>
  `
})
class Hote {
  montant: number | null = null;
  motif = '';
  compte: number | null = null;
  avecCompte = false;
  envois = 0;
}

describe('Validation des formulaires ngModel', () => {
  let fixture: ComponentFixture<Hote>;
  let form: HTMLFormElement;

  async function soumettre(): Promise<void> {
    form.requestSubmit();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function saisir(id: string, valeur: string): Promise<void> {
    const champ = form.querySelector<HTMLInputElement>('#' + id)!;
    champ.value = valeur;
    champ.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const message = () => form.querySelector('.alerte-champs')?.textContent ?? null;
  const etoiles = () => Array.from(form.querySelectorAll('label .requis')).map((e) => e.closest('label')!.getAttribute('for'));

  beforeEach(async () => {
    fixture = TestBed.createComponent(Hote);
    fixture.detectChanges();
    await fixture.whenStable();
    form = fixture.nativeElement.querySelector('form');
  });

  it('marque d\'un astérisque les champs obligatoires, y compris selon une condition', async () => {
    expect(etoiles()).toEqual(['montant', 'motif']);
    fixture.componentInstance.avecCompte = true;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(etoiles()).toEqual(['montant', 'motif', 'compte']);
  });

  it('n\'envoie pas un formulaire incomplet et nomme les champs manquants, dans l\'ordre de l\'écran', async () => {
    await soumettre();
    expect(fixture.componentInstance.envois).toBe(0);
    expect(message()).toBe('Champs obligatoires à remplir : Montant, Motif.');
    fixture.detectChanges();
    const rouges = Array.from(form.querySelectorAll('.ng-invalid.ng-touched')).map((e) => e.id).filter(Boolean);
    expect(rouges).toEqual(['montant', 'motif']);
  });

  it('compte un texte fait d\'espaces comme vide et signale une valeur hors bornes', async () => {
    await saisir('montant', '0');
    await saisir('motif', '   ');
    await soumettre();
    expect(fixture.componentInstance.envois).toBe(0);
    expect(message()).toBe('Champs obligatoires à remplir : Motif. Valeurs à corriger : Montant.');
  });

  it('envoie un formulaire complet et retire le message', async () => {
    await soumettre();
    await saisir('montant', '5000');
    await saisir('motif', 'Achat de float');
    expect(message()).toBeNull();
    await soumettre();
    expect(fixture.componentInstance.envois).toBe(1);
  });
});
