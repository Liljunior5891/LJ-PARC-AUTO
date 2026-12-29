import { ouvrirPage } from '../../testing/page-essai';
import { Reversements } from './reversements';

describe('Reversements', () => {
  const vue = { tauxCommission: 5, solde: { ventes: 20000, commission: 1000, reverse: 0, demande: 0, disponible: 19000, enAttenteLivraison: 0, scolarite: 0, hotel: 12000 }, reversements: [], commandes: [] };

  it('demande un reversement, l\'annule, et dit pourquoi le serveur refuse', async () => {
    const e = await ouvrirPage(Reversements, { repondre: () => vue });
    const p = e.f.componentInstance;
    expect(e.lectures).toEqual(['/marketplace/reversements']);
    expect(e.texte()).toContain('Acomptes d\'hotel');
    p.ouvrirDemande();
    p.envoyer();
    expect(p.erreur()).toContain('Indiquez le montant');
    p.coordonnees = ' 90000000 ';
    p.envoyer();
    await e.stable();
    expect(p.info()).toBe('Demande envoyee a Nova.');
    p.annuler(7);
    await e.stable();
    expect(e.partis()).toEqual([
      ['POST /marketplace/reversements', { montant: 19000, moyen: 'MOBILE_MONEY', coordonnees: '90000000' }],
      ['DELETE /marketplace/reversements/7', null]
    ]);
    e.reglage.refus = /DELETE/;
    p.annuler(7);
    await e.stable();
    expect(e.texte()).toContain('Refus du serveur');
  });
});
