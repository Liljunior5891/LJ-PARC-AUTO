import { HttpErrorResponse, HttpRequest, HttpResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, asapScheduler, observeOn, of, throwError } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { OperationService } from '../../../core/operation/operation.service';
import { CommandePdv } from './commande';

/**
 * La commande d'une table vue de l'exterieur : on agit sur la page comme un serveur ou un caissier et on
 * verifie ce qui part au serveur. Rien ici ne depend du decoupage interne de l'ecran.
 */
describe('CommandePdv', () => {
  const plat = { id: 1, nom: 'Poulet braise', code: 'P1', codeBarres: '11111111', prixVente: 3000, categorieId: 5, categorieNom: 'Plats', suiviStock: false, stockActuel: 0, actif: true };
  const biere = { id: 2, nom: 'Biere', code: 'B1', codeBarres: '22222222', prixVente: 800, categorieId: 6, suiviStock: true, stockActuel: 4, actif: true };
  const steak = { id: 3, nom: 'Steak', code: 'S1', prixVente: 4000, categorieId: 7, suiviStock: false, stockActuel: 0, actif: true };
  const groupe = { id: 9, nom: 'Cuisson', choixUnique: true, categorieIds: [7], choix: [{ libelle: 'Saignant', prix: 0 }, { libelle: 'Double', prix: 500 }] };
  const ligne = (id: number, statut: string, autres: object = {}) => ({ id, articleId: 1, libelle: 'Poulet braise', prixUnitaire: 3000, quantite: 2, total: 6000,
    statut, payee: false, envoi: 1, envoyeeLe: '2026-12-28T10:00:00Z', options: [], ...autres });
  const resume = (autres: object = {}) => ({ id: 7, numero: 'C-7', repere: 'T4', tableId: 40, serveurNom: 'Awa', statut: 'OUVERTE', couverts: 3,
    ouverteLe: new Date(Date.now() - 65 * 60000).toISOString(), total: 6000, resteAPayer: 6000, aEnvoyer: 0, enPreparation: 0, pretes: 0, aValider: 0, ...autres });
  const table = (id: number, nom: string, commande: object | null = null, autres: object = {}) => ({ table: { id, nom, places: 4 }, commande, ...autres });

  /** La page sans ses mises en forme : espaces et separateurs de milliers dependent du navigateur. */
  const lisible = (t: string | null) => (t ?? '').replace(/[\s\u202f\u00a0]+/g, ' ').replace(/(\d),(?=\d{3})/g, '$1 ').trim();

  type Options = { lignes?: object[]; resume?: object; role?: 'serveur' | 'caissier' | 'gerant'; id?: number; sansCaisse?: boolean; refus?: RegExp; enCours?: object[]; reunies?: object[] };

  async function ouvrir(o: Options = {}) {
    localStorage.clear();
    const envois: { methode: string; url: string; corps: any }[] = [];
    const lectures: string[] = [];
    const minuteries: (() => void)[] = [];
    spyOn(window, 'setInterval').and.callFake(((f: () => void) => minuteries.push(f)) as never);
    const commande = { resume: resume({ tablesReunies: o.reunies, ...o.resume }), lignes: o.lignes ?? [] };
    const reglage = { refus: o.refus ?? null as RegExp | null, commande };
    const ticket = { id: 50, numero: 'T-50', dateVente: '2026-12-28T10:00:00Z', lignes: [], total: 6000, montantRecu: 10000, monnaieRendue: 4000, modePaiementLibelle: 'Especes', statut: 'VALIDEE' };
    const repondre = (r: HttpRequest<unknown>): unknown => {
      const url = r.urlWithParams.replace(/^.*\/api\/pdv/, '').replace(/^.*\/api/, '').replace('/restauration', '');
      if (r.method !== 'GET') {
        envois.push({ methode: r.method, url, corps: r.body });
        if (/encaissement$/.test(url)) { return { commande: { ...reglage.commande, resume: resume({ ...o.resume, statut: 'ENCAISSEE', resteAPayer: 0 }) }, ticket }; }
        if (/duplicata$/.test(url)) { return { id: 61, type: 'DUPLICATA', imprimanteNom: 'Cuisine', imprimanteMode: 'RESEAU', statut: 'ATTENTE' }; }
        return reglage.commande;
      }
      lectures.push(url);
      if (url === '/plan') {
        const c = resume();
        return { salles: [{ salle: { id: 1, nom: 'Salle' }, tables: [table(40, 'T4', c), table(41, 'T5', c), table(42, 'T6'), table(43, 'T7', null, { reservation: { dateHeure: '2026-12-28T19:30:00' } })] }], sansTable: o.enCours ?? [] };
      }
      if (/^\/commandes\/\d+$/.test(url)) { return reglage.commande; }
      if (url === '/options') { return [groupe]; }
      if (/^\/impression\/commandes/.test(url)) { return [{ id: 60, type: 'BON', imprimanteNom: 'Cuisine', envoi: 1, statut: 'IMPRIME', imprimePar: 'Kofi' }]; }
      if (/chambre/.test(url)) { return { actif: true, sejours: [{ id: 3, chambre: '12', client: 'Yao' }] }; }
      if (url === '/articles/caisse') { return [plat, biere, steak]; }
      if (url === '/categories') { return [{ id: 5, nom: 'Plats', actif: true }, { id: 6, nom: 'Bar', actif: true }, { id: 8, nom: 'Ancienne', actif: false }]; }
      if (/ouvertes/.test(url)) { return o.sansCaisse ? [] : [{ id: 20, caisseId: 30, caisseNom: 'Caisse 1', numero: 'S-20', statut: 'OUVERTE', nombreVentes: 0, chiffreAffaires: 0 }]; }
      return /societe|parametres/.test(url) ? { nom: 'Baobab' } : [];
    };
    const parametres = new BehaviorSubject(convertToParamMap(o.id === 0 ? {} : { id: String(o.id ?? 7) }));
    const role = o.role ?? 'gerant';
    TestBed.configureTestingModule({
      imports: [CommandePdv],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: parametres, snapshot: { queryParamMap: convertToParamMap({ sejour: '3' }) } } },
        provideHttpClient(withInterceptors([(r) => {
          if (reglage.refus?.test(r.method + ' ' + r.url)) {
            envois.push({ methode: 'REFUS', url: r.url.replace(/^.*restauration/, ''), corps: r.body });
            return throwError(() => new HttpErrorResponse({ status: 409, error: { message: 'Refus du serveur' } })).pipe(observeOn(asapScheduler));
          }
          return of(new HttpResponse({ status: 200, body: repondre(r) })).pipe(observeOn(asapScheduler));
        }])),
        { provide: AuthService, useValue: { estRestauration: () => true, estMateriaux: () => false, estPoste: () => false, connecte: () => true,
          aRole: (...roles: string[]) => roles.includes({ gerant: 'GERANT', caissier: 'CAISSIER', serveur: 'SERVEUR' }[role]), aModule: () => true,
          utilisateur: () => ({ id: 1, nomComplet: 'Kofi' }) } }
      ]
    });
    const demander = spyOn(TestBed.inject(OperationService), 'demander').and.resolveTo(true);
    spyOn(window, 'open').and.returnValue(null);
    const routeur = TestBed.inject(Router);
    const naviguer = spyOn(routeur, 'navigate').and.resolveTo(true);
    const naviguerUrl = spyOn(routeur, 'navigateByUrl').and.resolveTo(true);
    const f = TestBed.createComponent(CommandePdv);
    const page = f.nativeElement as HTMLElement;
    const stable = async () => { for (let i = 0; i < 4; i++) { f.detectChanges(); await new Promise((r) => setTimeout(r)); } f.detectChanges(); };
    await stable();
    const texte = () => lisible(page.textContent);
    const cliquer = async (libelle: string) => {
      const b = [...page.querySelectorAll('button')].reverse().find((x) => lisible(x.getAttribute('aria-label') ?? x.textContent).startsWith(libelle));
      if (!b) { throw new Error(`Bouton absent : ${libelle}`); }
      expect(b.disabled).withContext(libelle).toBeFalse();
      b.click();
      await stable();
    };
    const saisir = async (selecteur: string, valeur: string) => {
      const champ = page.querySelector<HTMLInputElement>(selecteur)!;
      champ.value = valeur;
      champ.dispatchEvent(new Event('input'));
      await stable();
    };
    const entree = async (selecteur: string) => {
      page.querySelector(selecteur)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
      await stable();
    };
    const touche = async (key: string) => { document.body.dispatchEvent(new KeyboardEvent('keydown', { key, cancelable: true, bubbles: true })); await stable(); };
    const valider = async () => { page.querySelector('form')!.dispatchEvent(new Event('submit')); await stable(); };
    return { page, texte, cliquer, saisir, entree, touche, valider, envois, lectures, minuteries, reglage, parametres, naviguer, naviguerUrl, demander, stable };
  }

  it('montre la carte, la table et les bons de preparation', async () => {
    const e = await ouvrir({ lignes: [ligne(1, 'A_PREPARER'), ligne(2, 'BROUILLON', { consigne: 'Sans piment' })] });
    expect(e.texte()).toContain('Tout3 articles');
    expect(e.texte()).toContain('Plats1 articles');
    expect(e.texte()).not.toContain('Ancienne');
    expect(e.texte()).toContain('Table T4Awa · 3 pers. · 1 h 05');
    expect(e.texte()).toContain('1 bon de preparation');
    expect(e.texte()).toContain('Cuisine · Bon · envoi 1 imprime par Kofi');
    expect(e.texte()).toContain('Reste a payer12 000 F');
    await e.cliquer('Reimprimer');
    expect(e.envois).toEqual([{ methode: 'POST', url: '/impression/bons/60/duplicata', corps: {} }]);
    expect(e.texte()).toContain('Duplicata envoye a Cuisine.');
    expect(e.lectures.filter((x) => x.startsWith('/impression/commandes')).length).toBe(2);
    await e.cliquer('🍽️Bar');
    expect(e.page.querySelectorAll('.plat').length).toBe(1);
  });

  it('ajoute un article, change sa quantite, le retire et note une consigne', async () => {
    const e = await ouvrir({ lignes: [ligne(2, 'BROUILLON')] });
    await e.cliquer('Ajouter Biere');
    await e.cliquer('Ajouter un');
    await e.cliquer('Retirer un');
    await e.cliquer('Retirer Poulet');
    await e.cliquer('+ consigne');
    await e.cliquer('Bien cuit');
    await e.cliquer('A point');
    await e.valider();
    expect(e.envois).toEqual([
      { methode: 'POST', url: '/commandes/7/lignes', corps: { articleId: 2, quantite: 1, note: undefined, options: undefined } },
      { methode: 'PUT', url: '/commandes/7/lignes/2', corps: { quantite: 3, note: undefined, options: undefined } },
      { methode: 'PUT', url: '/commandes/7/lignes/2', corps: { quantite: 1, note: undefined, options: undefined } },
      { methode: 'DELETE', url: '/commandes/7/lignes/2', corps: null },
      { methode: 'PUT', url: '/commandes/7/lignes/2', corps: { quantite: 2, note: 'Bien cuit, A point', options: [] } }
    ]);
    expect(e.page.querySelector('app-modale')).toBeNull();
  });

  it('compose un plat a options', async () => {
    const e = await ouvrir();
    await e.cliquer('Ajouter Steak');
    expect(e.envois).toEqual([]);
    await e.cliquer('Saignant');
    await e.cliquer('Double + 500 F');
    expect(lisible(e.page.querySelector('app-modale')!.textContent)).toContain('4 500 F');
    await e.saisir('#note', 'Sans sel');
    await e.valider();
    expect(e.envois[0].corps).toEqual({ articleId: 3, quantite: 1, note: 'Sans sel', options: [{ groupeId: 9, libelle: 'Double', prix: 500 }] });
  });

  it('trouve un article par son code ou par la douchette', async () => {
    const e = await ouvrir();
    await e.saisir('input[type=search]', '22222222');
    await e.entree('input[type=search]');
    await e.saisir('input[type=search]', 'poul');
    await e.entree('input[type=search]');
    await e.saisir('input[type=search]', 'inconnu');
    await e.entree('input[type=search]');
    expect(e.envois.map((x) => x.corps.articleId)).toEqual([2, 1]);
    expect(e.texte()).toContain('Aucun article pour « inconnu »');
    await e.saisir('input[type=search]', '');
    for (const c of '22222222') { document.body.dispatchEvent(new KeyboardEvent('keydown', { key: c, bubbles: true })); }
    await e.touche('Enter');
    expect(e.envois.length).toBe(3);
  });

  it('ouvre une vente au comptoir avec le premier article', async () => {
    const e = await ouvrir({ id: 0 });
    expect(e.texte()).toContain('Vente au comptoir');
    expect(e.page.querySelector<HTMLInputElement>('input[name=client]')!.value).toContain('Yao');
    await e.saisir('input[name=client]', ' Kossi ');
    await e.cliquer('Ajouter Poulet');
    expect(e.envois.map((x) => [x.url, x.corps])).toEqual([['/commandes', { libelle: 'Kossi', sessionId: 20 }],
      ['/commandes/7/lignes', { articleId: 1, quantite: 1, note: undefined, options: undefined }]]);
    expect(e.naviguer).toHaveBeenCalledWith(['/pdv/commandes', 7], { replaceUrl: true });
    e.reglage.refus = /POST .*lignes/;
    await e.cliquer('Ajouter Poulet');
    expect(e.naviguer).toHaveBeenCalledWith(['/pdv/commandes', 7], { replaceUrl: true, state: { refus: 'Refus du serveur' } });
    e.reglage.refus = /POST .*commandes$/;
    await e.cliquer('Ajouter Poulet');
    expect(e.texte()).toContain('Refus du serveur');
    e.parametres.next(convertToParamMap({ id: '7' }));
    await e.stable();
    expect(e.texte()).toContain('Table T4');
    expect(e.texte()).not.toContain('Refus du serveur');
  });

  it('envoie en preparation apres confirmation', async () => {
    const e = await ouvrir({ lignes: [ligne(2, 'BROUILLON')] });
    e.demander.and.resolveTo(false);
    await e.cliquer('Envoyer en preparation');
    expect(e.envois).toEqual([]);
    e.demander.and.resolveTo(true);
    await e.cliquer('Envoyer en preparation · 6 000 F');
    expect(e.envois[0].url).toBe('/commandes/7/envoi');
    expect(e.texte()).toContain('Commande envoyee en preparation.');
  });

  it('transmet la commande du serveur a la caisse', async () => {
    const e = await ouvrir({ role: 'serveur', lignes: [ligne(2, 'BROUILLON')] });
    expect(e.texte()).not.toContain('bon de preparation');
    await e.cliquer('Transmettre a la caisse');
    expect(e.envois[0].url).toBe('/commandes/7/transmission');
    expect(e.texte()).toContain('elle partira en preparation des sa validation');
  });

  it('valide ou refuse les demandes du client, repond a son appel', async () => {
    const e = await ouvrir({ resume: { appel: 'ADDITION', appelLe: new Date().toISOString() }, lignes: [ligne(3, 'PROPOSEE', { origine: 'CLIENT' })] });
    expect(e.texte()).toContain('Commande du client · 6 000 F');
    await e.cliquer('J\'y vais');
    await e.cliquer('Valider et envoyer');
    expect(e.texte()).toContain('Commande validee');
    await e.cliquer('Refuser');
    expect(e.texte()).toContain('Commande du client refusee.');
    expect(e.envois.map((x) => x.url)).toEqual(['/commandes/7/appel/prise-en-compte', '/commandes/7/demandes/validation', '/commandes/7/demandes/refus']);
    e.reglage.commande = { ...e.reglage.commande, lignes: [ligne(3, 'PROPOSEE', { origine: 'SERVEUR' })] };
    e.minuteries.forEach((m) => m());
    await e.stable();
    expect(e.texte()).toContain('Saisie par Awa');
    await e.cliquer('Refuser');
    expect(e.texte()).toContain('reviennent a corriger');
  });

  it('sert, annule une ligne, imprime l\'addition', async () => {
    const e = await ouvrir({ lignes: [ligne(4, 'PRETE'), ligne(5, 'EN_PREPARATION')] });
    expect(e.texte()).toContain('2 article(s) a servir avant l\'encaissement');
    await e.cliquer('🔔 1 article(s)');
    await e.cliquer('Servi ✓');
    await e.cliquer('Annuler');
    await e.cliquer('Imprimer l\'addition');
    expect(e.envois.map((x) => [x.url, x.corps])).toEqual([['/commandes/7/service', []], ['/commandes/7/service', [4]],
      ['/commandes/7/lignes/5/annulation', {}], ['/commandes/7/addition', {}]]);
    e.reglage.refus = /service/;
    await e.cliquer('Servi ✓');
    expect(e.texte()).toContain('Refus du serveur');
  });

  it('regle les couverts, deplace, reunit, separe et annule la table', async () => {
    const e = await ouvrir({ reunies: [{ id: 44, nom: 'T8' }] });
    await e.cliquer('Reglages de la table');
    expect(e.page.querySelector<HTMLInputElement>('#couverts')!.value).toBe('3');
    await e.saisir('#couverts', '5');
    await e.valider();
    await e.cliquer('Reglages de la table');
    await e.cliquer('Separer la table T8');
    await e.cliquer('Changer de table');
    expect(e.texte()).toContain('T7 · 4 pl. · reservee 19:30');
    await e.cliquer('T6');
    expect(e.texte()).toContain('Commande deplacee sur la table T6.');
    await e.cliquer('Reglages de la table');
    await e.cliquer('Reunir une table');
    await e.cliquer('T7');
    expect(e.texte()).toContain('Table T7 reunie');
    await e.cliquer('Reglages de la table');
    await e.cliquer('Annuler la commande');
    expect(e.envois.map((x) => [x.methode, x.url, x.corps])).toEqual([['PUT', '/commandes/7', { couverts: 5, note: undefined }],
      ['DELETE', '/commandes/7/tables/44', null], ['POST', '/commandes/7/transfert', { tableId: 42 }], ['POST', '/commandes/7/tables/43', {}],
      ['POST', '/commandes/7/annulation', {}]]);
    expect(e.naviguerUrl).toHaveBeenCalledOnceWith('/pdv/salle');
  });

  it('encaisse toute l\'addition, remise deduite', async () => {
    const e = await ouvrir({ lignes: [ligne(4, 'SERVIE')] });
    await e.cliquer('Encaisser 6 000 F');
    expect(e.page.querySelector<HTMLInputElement>('#recu')!.value.replace(/\D/g, '')).toBe('6000');
    await e.saisir('#remise', '500');
    expect([...e.page.querySelectorAll('.billets button')].map((b) => b.textContent!.replace(/\D/g, ''))).toEqual(['5500', '6000', '10000']);
    await e.saisir('#recu', '5000');
    expect(e.texte()).toContain('Il manque500 F');
    await e.cliquer('10 000');
    expect(e.texte()).toContain('Monnaie a rendre4 500 F');
    await e.valider();
    expect(e.envois).toEqual([{ methode: 'POST', url: '/commandes/7/encaissement',
      corps: { lignes: undefined, remise: 500, modePaiement: 'ESPECES', montantRecu: 10000, referencePaiement: undefined, sessionId: 20, sejourId: null } }]);
    expect(e.texte()).toContain('Paiement enregistre');
    expect(e.texte()).toContain('Commande reglee');
    await new Promise((r) => setTimeout(r, 60));
    await e.touche('F9');
    expect(e.texte()).not.toContain('Paiement enregistre');
    expect(e.naviguerUrl).toHaveBeenCalledOnceWith('/pdv/salle');
  });

  it('encaisse par convive, par mobile money et sur la note de chambre', async () => {
    const e = await ouvrir({ role: 'caissier', lignes: [ligne(4, 'SERVIE')], resume: { repere: 'Ch. 12 - Yao', tableId: null } });
    await e.touche('F7');
    expect(e.page.querySelector('#remise')).toBeNull();
    await e.saisir('#reference', 'MM-1');
    await e.cliquer('Par convive');
    await e.cliquer('Un Poulet braise de plus');
    e.reglage.refus = /encaissement/;
    await e.valider();
    expect(e.texte()).toContain('Refus du serveur');
    await e.cliquer('Retour');
    e.reglage.refus = null;
    await e.cliquer('Encaisser 6 000 F');
    expect(e.page.querySelector('app-choix-sejour')).not.toBeNull();
    await e.touche('F9');
    expect(e.envois.map((x) => x.corps)).toEqual([
      { lignes: [{ ligneId: 4, quantite: 1 }], remise: 0, modePaiement: 'MOBILE_MONEY', montantRecu: null, referencePaiement: 'MM-1', sessionId: 20, sejourId: null },
      { lignes: undefined, remise: 0, modePaiement: 'CHAMBRE', montantRecu: null, referencePaiement: undefined, sessionId: 20, sejourId: 3 }
    ]);
    await e.cliquer('Retour au plan');
    expect(e.naviguerUrl).toHaveBeenCalledOnceWith('/pdv/comptoir');
  });

  it('classe et retrouve les autres commandes', async () => {
    const e = await ouvrir({ enCours: [resume({ id: 11, numero: 'C-11', repere: 'Kossi', tableId: null, aValider: 1, enLigne: true }),
      resume({ id: 12, numero: 'C-12', repere: 'Ama', tableId: null, pretes: 2 }), resume({ id: 13, numero: 'C-13', repere: 'Yao', tableId: null, enPreparation: 1 })] });
    expect(e.page.querySelector('.bouton-commandes .nombre')!.textContent).toBe('4');
    await e.cliquer('🧾Commandes');
    expect([...e.page.querySelectorAll('.groupe-commandes h3')].map((h) => h.textContent)).toEqual(['A valider / appels 1', 'Prets a servir 1', 'En cuisine 1', 'Servies 1']);
    expect(e.texte()).toContain('Commande en ligne : 1 article(s) a valider');
    expect(e.texte()).toContain('2 article(s) pret(s) a servir');
    expect(e.texte()).toContain('reste 6 000 F a regler');
    expect([...e.page.querySelectorAll('.filtres-tiroir option')].map((x) => x.textContent)).toEqual(['Toutes (4)', 'A traiter (2)', 'En salle (1)', 'Comptoir (2)', 'En ligne (1)']);
    await e.saisir('.tiroir input', 'ama');
    expect(e.page.querySelectorAll('.tuile-commande').length).toBe(1);
    await e.entree('.tiroir input');
    expect(e.naviguer).toHaveBeenCalledWith(['/pdv/commandes', 12]);
    expect(e.page.querySelector('.tiroir')).toBeNull();
    await e.cliquer('🧾Commandes');
    await e.touche('Escape');
    expect(e.page.querySelector('.tiroir')).toBeNull();
  });

  it('bloque la salle quand aucune caisse n\'est ouverte', async () => {
    const e = await ouvrir({ sansCaisse: true, lignes: [ligne(4, 'SERVIE')] });
    expect(e.texte()).toContain('Aucune commande ne peut etre prise');
    expect(e.texte()).toContain('Caisse fermee : encaissement impossible');
    await e.cliquer('Ajouter Poulet');
    expect(e.envois).toEqual([]);
    expect(e.texte()).toContain('un gerant doit ouvrir la session');
  });
});
