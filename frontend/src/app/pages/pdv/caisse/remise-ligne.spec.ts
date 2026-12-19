import { montantRemise, remiseAuDelaDuPlafond, remiseExcessive, repartirRemise } from './remise-ligne';
import { LecteurDouchette } from '../../../shared/code-barres';

describe('Remise sur une ligne du panier', () => {
  it('refuse une remise plus grande que la ligne au lieu de la ramener au montant', () => {
    expect(remiseExcessive(10000, { valeur: 500, pourcent: true })).toBeTrue();
    expect(montantRemise(10000, { valeur: 500, pourcent: true })).toBe(0);
    expect(montantRemise(10000, { valeur: 5008901090312320, pourcent: false })).toBe(0);
    expect(montantRemise(10000, { valeur: 10000, pourcent: false })).toBe(10000);
    expect(montantRemise(999, { valeur: 10, pourcent: true })).toBe(99);
  });

  it('repartit entre les lieux sans depasser le montant d\'une part', () => {
    expect(repartirRemise(999, [499.5, 499.5])).toEqual([499.5, 499.5]);
    expect(repartirRemise(100, [300, 600])).toEqual([33, 67]);
    expect(repartirRemise(0, [0, 0])).toEqual([0, 0]);
  });

  it('controle le plafond du caissier par produit, meme de meme nom, puis sur le ticket', () => {
    const a = { cle: '1', nom: 'Peinture', montant: 2000, remise: 1000 };
    const b = { cle: '2', nom: 'Peinture', montant: 20000, remise: 0 };
    expect(remiseAuDelaDuPlafond([a, b], 0, 10)).toContain('Peinture');
    expect(remiseAuDelaDuPlafond([{ ...a, remise: 200 }, b], 0, 10)).toBeNull();
    expect(remiseAuDelaDuPlafond([{ ...a, remise: 200 }, b], 2500, 10)).toContain('ticket');
  });

  it('reconnait une lecture de douchette dans le champ de remise, pas un montant tape vite', () => {
    const lus: string[] = [];
    const lecteur = new LecteurDouchette((code) => lus.push(code), 8, true);
    const champ = document.createElement('input');
    const taper = (texte: string) => [...texte, 'Enter'].forEach((key) => {
      const e = new KeyboardEvent('keydown', { key });
      Object.defineProperty(e, 'target', { value: champ });
      lecteur.touche(e);
    });
    taper('15000');
    expect(lus).toEqual([]);
    taper('8901090312320');
    expect(lus).toEqual(['8901090312320']);
    lecteur.arreter();
  });
});
