import { App } from './app';
import { ouvrirPage } from './testing/page-essai';

describe('App', () => {
  it('ouvre l\'application et relit l\'etat de la plateforme', async () => {
    const e = await ouvrirPage(App, { repondre: () => ({ maintenances: [] }) });
    expect(e.page.querySelector('router-outlet')).not.toBeNull();
    expect(e.lectures.some((u) => u.includes('plateforme'))).toBeTrue();
    e.f.destroy();
  });
});
