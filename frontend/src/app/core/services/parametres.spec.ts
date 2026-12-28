import { avecCleOperation } from './agences-hors-ligne.service';
import { parametres } from './parametres';

describe('parametres', () => {
  it('laisse de cote les filtres vides, garde zero et faux', () => {
    expect(parametres({ agenceId: null, du: undefined, q: '', page: 0, actif: false, statut: 'OUVERTE' }).toString()).toBe('page=0&actif=false&statut=OUVERTE');
  });

  it('joint la cle de l\'operation seulement si elle existe', () => {
    expect(avecCleOperation('k-1')).toEqual({ headers: { 'X-Cle-Operation': 'k-1' } });
    expect(avecCleOperation()).toEqual({});
  });
});
