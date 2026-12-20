import { placerChaises } from './dessin-table';

describe('placerChaises', () => {
  const parCote = (l: number, h: number, n: number) => {
    const chaises = placerChaises('RECTANGLE', l, h, n);
    return [0, 180, 270, 90].map((a) => chaises.filter((c) => c.angle === a).length);
  };

  it('dessine une chaise par place, quelle que soit la forme', () => {
    for (const n of [1, 2, 5, 12, 100]) {
      expect(placerChaises('RONDE', 10, 10, n).length).toBe(n);
      expect(placerChaises('CARREE', 10, 10, n).length).toBe(n);
    }
  });

  it('remplit les grands cotes avant les bouts', () => {
    expect(parCote(10, 10, 4)).toEqual([1, 1, 1, 1]);
    expect(parCote(18, 10, 4)).toEqual([2, 2, 0, 0]);
    expect(parCote(18, 10, 6)).toEqual([2, 2, 1, 1]);
    expect(parCote(10, 18, 4)).toEqual([0, 0, 2, 2]);
  });

  it('assoit les deux premiers face a face', () => {
    expect(placerChaises('RECTANGLE', 18, 10, 6).slice(0, 2).map((c) => c.angle)).toEqual([0, 180]);
  });

  it('tourne le dossier vers l\'exterieur autour d\'une table ronde', () => {
    const angles = placerChaises('RONDE', 10, 10, 4).map((c) => Math.round(c.angle));
    expect(angles).toEqual([0, 90, 180, 270]);
  });
});
