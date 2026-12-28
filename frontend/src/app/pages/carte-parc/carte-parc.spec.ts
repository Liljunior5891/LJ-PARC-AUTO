import { signal } from '@angular/core';
import { TempsReelService } from '../../core/services/temps-reel.service';
import { ouvrirPage } from '../../testing/page-essai';
import { CarteParc } from './carte-parc';

/** La carte du parc vue de l'exterieur : ce qu'elle dessine, ce qu'elle demande et ce qu'elle envoie. */
describe('CarteParc', () => {
  const vehicule = (id: number, immatriculation: string, autres: object = {}) => ({ camionId: id, immatriculation, latitude: 6.1 + id / 100, longitude: 1.2 + id / 100, statut: 'DISPONIBLE',
    statutLibelle: 'Disponible', horsConnexion: false, vitesseKmh: 0, derniereCommunication: new Date(Date.now() - 5 * 60000).toISOString(), typeDessin: 'CAMION', ...autres });
  const vehicules = [vehicule(1, 'TG-1'), vehicule(2, 'TG-2 <b>', { vitesseKmh: 45, statut: 'EN_MISSION', statutLibelle: 'En mission', chauffeurNom: 'Awa' }), vehicule(3, 'TG-3', { horsConnexion: true })];

  async function ouvrir(roles = ['ADMIN']) {
    const rappels: Record<string, (corps: string) => void> = {};
    const desabonner = jasmine.createSpy('desabonner');
    const e = await ouvrirPage(CarteParc, { roles, repondre: (url, r) => {
      if (/horaires/.test(url)) { return r.method === 'PUT' ? r.body : { heureDebut: 6, heureFin: 20 }; }
      if (r.method !== 'GET') { return { jeton: 'essai-jeton', adresse: '/gps/positions' }; }
      if (/\/jeton$/.test(url)) { return { actif: false }; }
      if (/traceurs$/.test(url)) { return [{ camionId: 1, immatriculation: 'TG-1', deviceId: 'D1', actif: true }, { camionId: 2, immatriculation: 'TG-2', deviceId: 'D2', actif: false }]; }
      if (/trajet/.test(url)) { return { camionId: 2, points: [{ latitude: 6.1, longitude: 1.2 }, { latitude: 6.2, longitude: 1.3 }], debut: '2026-12-28T08:00:00Z', fin: '2026-12-28T09:00:00Z', distanceKm: 12.5, nombreArrets: 2 }; }
      if (/zones/.test(url)) { return [{ id: 1, nom: 'Depot', latitude: 6.1, longitude: 1.2, rayonMetres: 500, couleur: '#00f', typeLibelle: 'Depot' }]; }
      if (/alertes/.test(url)) { return [{ id: 9, typeLibelle: 'Exces de vitesse', message: '110 km/h', horodatage: '2026-12-28T08:00:00Z', gravite: 'CRITIQUE' }]; }
      return vehicules;
    }, providers: [{ provide: TempsReelService, useValue: { connecte: signal(true), canal: (s: string) => s,
      abonner: (d: string, r: (corps: string) => void) => { rappels[d] = r; return desabonner; } } }] });
    document.body.appendChild(e.page);
    return { ...e, rappels, desabonner };
  }
  /** Leaflet cherche sa carte dans le document : l'ecran s'ouvre donc dans un document qui la contient. */
  beforeEach(() => {
    const vrai = document.getElementById.bind(document);
    const secours = document.createElement('div');
    spyOn(document, 'getElementById').and.callFake((id: string) => vrai(id) ?? (id === 'carte-parc' ? secours : null));
    pions = () => [...secours.querySelectorAll('.pion-camion'), ...document.querySelectorAll('.pion-camion')];
    traits = () => [...secours.querySelectorAll('path.leaflet-interactive'), ...document.querySelectorAll('path.leaflet-interactive')];
    fenetre = () => (secours.querySelector('.popup-parc') ?? document.querySelector('.popup-parc'))?.textContent ?? '';
  });
  let pions: () => Element[];
  let traits: () => Element[];
  let fenetre: () => string;

  it('dessine le parc et ses chiffres', async () => {
    const e = await ouvrir();
    expect(pions().map((p) => p.className)).toEqual(['pion-camion', 'pion-camion en-mouvement choisi', 'pion-camion hors-connexion']);
    expect(pions()[1].getAttribute('title')).toBe('TG-2 <b>');
    expect(traits().length).toBe(1);
    expect(e.texte()).toContain('en direct');
    expect(e.texte()).toContain('ChauffeurAAwa'.slice(0, 9));
    expect(e.texte()).toContain('il y a 5 min');
    expect(e.texte().match(/\d+%/g)).toEqual(['33%', '33%', '0%', '33%']);
    await e.cliquer('Vehicule suivant');
    expect(e.texte()).toContain('Hors connexion');
    expect(pions()[2].className).toContain('choisi');
    expect(fenetre()).toContain('hors connexion depuis');
    await e.cliquer('Vehicule suivant');
    expect(pions()[0].className).toContain('choisi');
    e.f.destroy();
    expect(e.desabonner).toHaveBeenCalledTimes(2);
  });

  it('suit les positions en direct', async () => {
    const e = await ouvrir();
    const position = (corps: object) => e.rappels['/gps/positions'](JSON.stringify(corps));
    position({ camionId: 1, latitude: 6.5, longitude: 1.5, vitesseKmh: 60, horodatage: new Date().toISOString() });
    position({ camionId: 2, latitude: 6.5, longitude: 1.5, vitesseKmh: 0, horodatage: '2020-01-01T00:00:00Z' });
    e.rappels['/gps/positions']('illisible');
    await new Promise((r) => setTimeout(r, 260));
    await e.stable();
    expect(pions().filter((p) => p.className.includes('en-mouvement')).length).toBe(2);
    const lectures = () => e.lectures.filter((x) => x.endsWith('/carte')).length;
    expect(lectures()).toBe(1);
    position({ camionId: 99, latitude: 6.5, longitude: 1.5, horodatage: new Date().toISOString() });
    await e.stable();
    expect(lectures()).toBe(2);
    e.rappels['/gps/alertes']('');
    await e.stable();
    expect(e.lectures.filter((x) => /alertes/.test(x)).length).toBe(3);
  });

  it('montre puis efface un trajet, cache les zones, traite une alerte', async () => {
    const e = await ouvrir();
    await e.saisir('input[type=date]', '2026-12-28');
    await e.cliquer('Trajet du jour');
    expect(e.lectures.at(-1)).toContain('/camions/2/trajet?debut=2026-12-28T00:00:00Z&fin=2026-12-28T23:59:59Z');
    expect(e.texte()).toContain('12.5 km · 2 arret(s)');
    expect(traits().length).toBe(3);
    await e.cliquer('◎');
    expect(traits().length).toBe(2);
    await e.cliquer('Effacer le trajet');
    expect(traits().length).toBe(0);
    await e.cliquer('Voir les alertes');
    expect(e.texte()).toContain('Exces de vitesse');
    await e.cliquer('Traiter');
    expect(e.partis()).toEqual([['PATCH /gps/alertes/9/traitement', {}]]);
    e.reglage.refus = /GET .*(carte|trajet)/;
    await e.cliquer('Trajet du jour');
    expect(e.texte()).toContain('Chargement du trajet impossible.');
    await e.cliquer('↻');
    expect(e.texte()).toContain('Chargement des positions impossible.');
  });

  it('regle les jetons des traceurs et les horaires', async () => {
    const e = await ouvrir();
    await e.cliquer('🔑');
    expect(e.texte()).toContain('Aucun jeton : les traceurs');
    await e.cliquer('Generer');
    await e.cliquer('Revoquer');
    await e.cliquer('Generer', e.page.querySelector('section[role=dialog] ul')!);
    expect(e.texte()).toContain('Jeton du traceur de TG-2');
    expect([...e.page.querySelectorAll<HTMLInputElement>('input[readonly]')].map((x) => x.value.replace(/^https?:.*?(?=\/gps)/, ''))).toEqual(['essai-jeton', 'X-Jeton-Gps: essai-jeton', '/gps/positions?jeton=essai-jeton']);
    e.reglage.refus = /DELETE/;
    await e.cliquer('Revoquer');
    expect(e.texte()).toContain('Refus du serveur');
    await e.choisir('section[role=dialog] select', '6 h');
    await e.cliquer('Enregistrer');
    expect(e.texte()).toContain('Alerte hors horaires desactivee.');
    expect(e.partis().map((x) => x[0])).toEqual(['POST /gps/jeton', 'DELETE /gps/traceurs/1/jeton', 'POST /gps/traceurs/2/jeton', 'DELETE /gps/traceurs/1/jeton', 'PUT /gps/reglages/horaires']);
  });

  it('reserve les jetons a l\'administrateur', async () => {
    expect((await ouvrir(['GESTIONNAIRE'])).bouton('🔑')).toBeUndefined();
  });
});
