import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormsModule, NgModel } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { ChampMontant, formaterMontant, lireMontant } from './champ-montant';

describe('Champ montant', () => {
  it('sépare les milliers', () => {
    expect(formaterMontant(1500000)).toBe('1 500 000');
    expect(formaterMontant(999)).toBe('999');
    expect(formaterMontant(-25000)).toBe('-25 000');
    expect(formaterMontant(null)).toBe('');
  });

  it('lit la saisie sans tenir compte des séparateurs', () => {
    expect(lireMontant('1 500 000')).toBe(1500000);
    expect(lireMontant('1.500.000 F')).toBe(1500000);
    expect(lireMontant('1500,50')).toBe(1500);
    expect(lireMontant('')).toBeNull();
    expect(lireMontant('-300')).toBe(300);
    expect(lireMontant('-300', true)).toBe(-300);
  });

  @Component({
    imports: [FormsModule, ChampMontant],
    template: `<input appMontant name="m" min="1" [(ngModel)]="montant" />`
  })
  class Hote {
    montant: number | null = 250000;
  }

  it('affiche le modèle formaté et renvoie un nombre', async () => {
    const fixture = TestBed.createComponent(Hote);
    fixture.detectChanges();
    await fixture.whenStable();
    const champ = fixture.debugElement.query(By.css('input'));
    const el = champ.nativeElement as HTMLInputElement;
    expect(el.value).toBe('250 000');
    expect(el.getAttribute('inputmode')).toBe('numeric');

    el.value = '1500000';
    el.dispatchEvent(new Event('input'));
    expect(el.value).toBe('1 500 000');
    expect(fixture.componentInstance.montant).toBe(1500000);

    el.value = '0';
    el.dispatchEvent(new Event('input'));
    expect(champ.injector.get(NgModel).errors).toEqual({ min: { min: 1, actual: 0 } });
  });
});
