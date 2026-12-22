import { Chambre, Reservation } from '../../../core/models/hotel';
import { parEtage, situer } from './situation-chambre';

const T = '2026-12-22';
const ch = (c: Partial<Chambre> = {}): Chambre => ({ id: 1, numero: '101', typeId: 1, etage: '1', etat: 'PROPRE', actif: true, ...c });
const r = (statut: string, arrivee: string, depart: string) => ({ id: 1, chambreId: 1, statut, arrivee, depart }) as Reservation;

describe('situer', () => {
  const s = (c: Chambre, l: Reservation[], jour = T) => situer(c, l, jour, T).situation;

  it('dit l\'etat du jour', () => {
    expect(s(ch(), [])).toBe('LIBRE');
    expect(s(ch({ etat: 'SALE' }), [])).toBe('MENAGE');
    expect(s(ch({ etat: 'HORS_SERVICE' }), [])).toBe('PANNE');
    expect(s(ch(), [r('CONFIRMEE', T, '2026-12-24')])).toBe('ARRIVEE');
    expect(s(ch(), [r('EN_COURS', '2026-12-20', '2026-12-24')])).toBe('OCCUPEE');
    expect(s(ch(), [r('EN_COURS', '2026-12-20', T)])).toBe('DEPART');
  });

  it('garde un depart en retard, et montre le client suivant', () => {
    const p = situer(ch(), [r('EN_COURS', '2026-12-18', '2026-12-20'), r('CONFIRMEE', T, '2026-12-23')], T, T);
    expect(p.situation).toBe('DEPART');
    expect(p.suivante?.statut).toBe('CONFIRMEE');
  });

  it('regarde un autre jour sans le menage d\'aujourd\'hui', () => {
    expect(s(ch({ etat: 'SALE' }), [], '2026-12-25')).toBe('LIBRE');
    expect(s(ch(), [r('EN_COURS', '2026-12-20', '2026-12-24')], '2026-12-25')).toBe('LIBRE');
    expect(s(ch(), [r('CONFIRMEE', '2026-12-24', '2026-12-27')], '2026-12-25')).toBe('RESERVEE');
  });
});

describe('parEtage', () => {
  it('range les etages de bas en haut, puis les lieux nommes et les chambres sans etage', () => {
    const p = [['101', '1er'], ['1', 'RDC'], ['110', '1'], ['201', '2'], ['T1', 'Terrasse'], ['X', null], ['102', '1']]
      .map(([numero, etage]) => situer(ch({ numero: numero!, etage }), [], T, T));
    const e = parEtage(p);
    expect(e.map((x) => x.libelle)).toEqual(['Rez-de-chaussée', 'Étage 1', 'Étage 2', 'Terrasse', 'Autres chambres']);
    expect(e[1].portes.map((x) => x.chambre.numero)).toEqual(['101', '102', '110']);
  });
});
