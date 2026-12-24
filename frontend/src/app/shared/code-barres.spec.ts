import { normaliserBadge } from './code-barres';

describe('normaliserBadge', () => {
  it('garde un numero deja correct, tirets compris', () => {
    expect(normaliserBadge(' 2026-0061 ')).toBe('2026-0061');
    expect(normaliserBadge('per-0004')).toBe('PER-0004');
  });

  it('redresse une douchette QWERTY sur un poste AZERTY', () => {
    expect(normaliserBadge('éàé-)àà-&')).toBe('2026-0061');
    expect(normaliserBadge('ECO)ààà"')).toBe('ECO-0003');
  });
});
