import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ArticlePdv } from '../../../core/models/pdv';
import { AchatsService } from '../../../core/services/achats.service';
import { PdvService } from '../../../core/services/pdv.service';
import { FormulaireCommande } from './formulaire-commande';

describe('FormulaireCommande : total de la ligne', () => {
  const barre = { id: 1, nom: 'Barre de 12', code: 'ART-1', suiviStock: false, stockActuel: 0, stockDisponible: 0, prixAchat: 2000 } as ArticlePdv;

  async function ouvrir() {
    TestBed.configureTestingModule({
      imports: [FormulaireCommande],
      providers: [
        { provide: PdvService, useValue: { articles: () => of({ content: [barre] }) } },
        { provide: AchatsService, useValue: { fournisseursActifs: () => of([]) } }
      ]
    });
    const f = TestBed.createComponent(FormulaireCommande);
    f.componentRef.setInput('preremplissage', [barre]);
    const stable = async () => { f.detectChanges(); await f.whenStable(); f.detectChanges(); };
    await stable();
    const champ = (debut: string) =>
      (f.nativeElement as HTMLElement).querySelector<HTMLInputElement>(`input[aria-label^="${debut} de"]`)!;
    const saisir = async (debut: string, valeur: string) => {
      champ(debut).value = valeur;
      champ(debut).dispatchEvent(new Event('input'));
      await stable();
    };
    const lire = (debut: string) => champ(debut).value.replace(/\s/g, ' ');
    return { f, saisir, lire };
  }

  it('calcule le cout unitaire, meme si la quantite est saisie apres le total', async () => {
    const { f, saisir, lire } = await ouvrir();
    await saisir('Total', '360000');
    expect(lire('Cout')).toBe('360 000');
    await saisir('Quantite', '188');
    expect(lire('Total')).toBe('360 000');
    expect(lire('Cout')).toBe('1 914,893617');
    expect(f.componentInstance.total()).toBe(360000);
  });

  it('recalcule le total quand le cout est saisi, et vide le cout avec le total', async () => {
    const { saisir, lire } = await ouvrir();
    await saisir('Total', '360000');
    await saisir('Cout', '1500');
    await saisir('Quantite', '10');
    expect(lire('Total')).toBe('15 000');
    await saisir('Total', '');
    expect(lire('Cout')).toBe('');
  });
});
