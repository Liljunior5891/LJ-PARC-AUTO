import { francs, montantsDesParts, quantiteAuMillieme } from './montant';

describe('Montants au franc', () => {
  it('arrondit au franc le plus proche, comme le serveur', () => {
    expect(francs(0.333 * 1750)).toBe(583);
    expect(francs(12.5)).toBe(13);
    // 1,005 x 100 vaut 100,49999999999999 pour le navigateur.
    expect(francs(1.005 * 100)).toBe(101);
    expect(quantiteAuMillieme(0.1 + 0.2)).toBe(0.3);
  });

  it('partage une ligne entre des lieux sans gagner ni perdre un franc', () => {
    expect(montantsDesParts(1001, [0.5, 0.5])).toEqual([501, 500]);
    expect(montantsDesParts(1000, [0.333, 0.333, 0.334]).reduce((s, m) => s + m, 0)).toBe(1000);
  });
});
