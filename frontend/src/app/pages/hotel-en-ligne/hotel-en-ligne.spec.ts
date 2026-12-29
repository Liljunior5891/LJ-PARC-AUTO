import { HttpBackend, HttpRequest, HttpResponse } from '@angular/common/http';
import { of } from 'rxjs';
import { ouvrirPage } from '../../testing/page-essai';
import { HotelEnLigne } from './hotel-en-ligne';

/** La page publique d'un hotel : elle parle au serveur sans compte, donc sans passer par les intercepteurs. */
describe('HotelEnLigne', () => {
  const suivi = { jeton: 'j/1', numero: 'R-1', statut: 'CONFIRMEE', typeNom: 'Suite', arrivee: '2026-12-29', depart: '2026-12-30', nuits: 1, adultes: 1, clientNom: 'Awa', total: 20000, paye: 0, message: '' };
  const ouvrir = async (route: Record<string, string>) => {
    const appels: [string, unknown][] = [];
    const serveur = { handle: (r: HttpRequest<unknown>) => {
      const url = r.urlWithParams.replace(/^.*?\/api(?=\/)/, '');
      appels.push([`${r.method} ${url}`, r.body]);
      return of(new HttpResponse({ status: 200, body: r.method === 'POST' || /reservations/.test(url) ? suivi
        : /disponibilites/.test(url) ? [{ typeId: 3, nom: 'Suite', capacite: 2, nuits: 1, total: 20000, taxe: 500, restantes: 2 }]
        : { code: 'le lac', nom: 'Hotel du Lac', heureArrivee: '14:00', heureDepart: '12:00', taxeSejour: 500, acomptePourcent: 30, paiementArrivee: false, paiementEnLigne: true } }));
    } };
    const e = await ouvrirPage(HotelEnLigne, { repondre: () => null, route, providers: [{ provide: HttpBackend, useValue: serveur }] });
    return { ...e, appels };
  };

  it('cherche une chambre et la reserve', async () => {
    const { f, texte, appels, naviguer } = await ouvrir({ code: 'le lac' });
    const p = f.componentInstance;
    expect(texte()).toContain('Hotel du Lac');
    p.arrivee = '2026-12-29'; p.depart = '2026-12-30';
    p.chercher();
    p.choisie.set(p.offres()![0]);
    expect(p.acompte()).toBe(6200);
    Object.assign(p.d, { clientNom: ' Awa ', telephone: '90 00 00 00' });
    p.reserver();
    expect(appels).toEqual([
      ['GET /public/hotel/le%20lac', null],
      ['GET /public/hotel/le%20lac/disponibilites?arrivee=2026-12-29&depart=2026-12-30&personnes=1', null],
      ['POST /public/hotel/le%20lac/reservations', { typeId: 3, arrivee: '2026-12-29', depart: '2026-12-30', adultes: 1, enfants: 0, clientNom: 'Awa',
        telephone: '90 00 00 00', email: null, paiement: 'MOBILE_MONEY', reseau: 'FLOOZ', telephonePaiement: '90 00 00 00' }]
    ]);
    expect(naviguer).toHaveBeenCalledWith(['/hotel-en-ligne', 'le lac', 'suivi', 'j/1']);
  });

  it('retrouve une reservation par son lien', async () => {
    const { f, texte, appels } = await ouvrir({ code: 'le lac', jeton: 'j/1' });
    expect(appels.at(-1)![0]).toBe('GET /public/hotel/le%20lac/reservations/j%2F1');
    expect(texte()).toContain('R-1');
    f.destroy();
  });
});
