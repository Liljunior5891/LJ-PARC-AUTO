import { ouvrirPage } from '../../testing/page-essai';
import { PreferencesNotifications } from './preferences-notifications';

describe('PreferencesNotifications', () => {
  const vue = { numeroWhatsapp: '90000000', numeroVerifie: false, whatsappBranche: true, emails: ['a@b.tg'],
    types: [{ type: 'T1', libelle: 'Echeance', description: '', whatsapp: false, email: true, emailObligatoire: true }, { type: 'T2', libelle: 'Stock', description: '', module: 'Point de vente', whatsapp: true, email: false }] };
  const base = '/notifications/preferences';

  it('enregistre les choix, confirme le numero et envoie un essai', async () => {
    const e = await ouvrirPage(PreferencesNotifications, { repondre: (u) => u.endsWith('/verification') ? { numero: '90000000' } : u.endsWith('/essai') ? null : vue });
    const p = e.f.componentInstance;
    expect(e.lectures).toEqual([base]);
    p.tout('whatsapp');
    expect(p.modifie()).toBeTrue();
    p.enregistrer();
    await e.stable();
    p.demanderCode();
    await e.stable();
    expect(p.info()).toContain('+228 90 00 00 00');
    p.code = ' 1234 ';
    p.confirmerCode();
    await e.stable();
    expect(p.codeEnvoye()).toBeFalse();
    p.essai();
    await e.stable();
    expect(e.partis()).toEqual([
      [`PUT ${base}`, { types: [{ type: 'T1', whatsapp: true, email: true }, { type: 'T2', whatsapp: true, email: false }] }],
      [`POST ${base}/verification`, null], [`POST ${base}/verification/confirmation`, { code: '1234' }], [`POST ${base}/essai`, null]
    ]);
    e.reglage.refus = /essai/;
    p.essai();
    await e.stable();
    expect(e.texte()).toContain('Refus du serveur');
  });
});
