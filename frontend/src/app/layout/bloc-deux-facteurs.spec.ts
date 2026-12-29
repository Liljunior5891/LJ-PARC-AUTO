import { ouvrirPage } from '../testing/page-essai';
import { BlocDeuxFacteurs } from './bloc-deux-facteurs';

describe('BlocDeuxFacteurs', () => {
  it('prepare, active puis retire la double authentification', async () => {
    const deuxFacteursActives = jasmine.createSpy();
    const e = await ouvrirPage(BlocDeuxFacteurs, { auth: { deuxFacteursActives }, repondre: (u) => u.endsWith('preparation') ? { secret: 'S', adresse: 'otpauth://x', codeQrSvg: '<svg/>' }
      : u.endsWith('/activation') ? { codesSecours: ['AAA', 'BBB'] } : { actif: false, codesSecoursRestants: 0 } });
    const p = e.f.componentInstance;
    p.preparer();
    await e.stable();
    p.code = ' 123456 ';
    p.activer();
    await e.stable();
    expect(e.texte()).toContain('AAA');
    p.terminer();
    expect(deuxFacteursActives).toHaveBeenCalled();
    p.code = '654321';
    p.motDePasse = 'essai';
    p.desactiver();
    await e.stable();
    const base = '/auth/deux-facteurs';
    expect(e.partis()).toEqual([[`POST ${base}/preparation`, null], [`POST ${base}/activation`, { code: '123456' }], [`POST ${base}/desactivation`, { motDePasse: 'essai', code: '654321' }]]);
    expect(e.lectures).toEqual([base, base, base]);
  });
});
