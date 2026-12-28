import { HttpBackend, HttpErrorResponse, HttpRequest, HttpResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ExamenHorsLigneService } from '../../../core/services/examen-hors-ligne.service';
import { PassationEleve } from './passation-eleve';

/**
 * L'examen vu par l'eleve : on agit sur la page et on verifie ce qui part au serveur et ce qui reste sur
 * l'appareil. Rien ici ne depend du decoupage interne de l'ecran.
 */
describe('PassationEleve', () => {
  const question = (id: number, type: string, contenu: object = {}, autres: object = {}) =>
    ({ id, numero: id, type, enonce: `Enonce ${id}`, points: 2, contenu, mediaNature: null, dureeSecondes: null, ...autres });
  const questions = [
    question(1, 'QCM_UNIQUE', { choix: [{ id: 'a', texte: 'Lome' }, { id: 'b', texte: 'Accra' }] }),
    question(2, 'QCM_MULTIPLE', { nombreBonnes: 2, choix: [{ id: 'a', texte: 'Un' }, { id: 'b', texte: 'Deux' }, { id: 'c', image: 'data:,' }] }),
    question(3, 'VRAI_FAUX'),
    question(4, 'REPONSE_COURTE'),
    question(5, 'NUMERIQUE', { unite: 'kg' }),
    question(6, 'APPARIEMENT', { gauche: [{ id: 'g1', texte: 'Togo' }], droite: [{ id: 'd1', texte: 'Lome' }, { id: 'd2', texte: 'Accra' }] }),
    question(7, 'ORDRE', { elements: [{ id: 'x', texte: 'Premier' }, { id: 'y', texte: 'Second' }] }),
    question(8, 'TEXTE_A_TROUS', { texte: 'Le [[t1]] est grand' }),
    question(9, 'REDACTION', { motsMax: 3 }),
    question(10, 'FICHIER', { extensions: ['pdf'] })
  ];
  const horsLigneCopie = {
    examenId: 8, commenceeLe: '2026-12-28T08:00:00Z', cle: 'cle', secret: 'secret', preuve: 'preuve', sel: 'sel', iterations: 1,
    empreintes: [], annoncee: false, codeAcces: 'ACCES'
  };

  let decalageHorloge = 0;
  let minuteries: (() => void)[] = [];

  beforeEach(() => {
    localStorage.clear();
    decalageHorloge = 0;
    minuteries = [];
    const vraie = Date.now.bind(Date);
    spyOn(Date, 'now').and.callFake(() => vraie() + decalageHorloge);
    spyOn(window, 'setInterval').and.callFake(((f: () => void) => minuteries.push(f)) as never);
  });
  afterEach(() => localStorage.clear());

  type Options = { passation?: object; etat?: object; reprise?: number; envoi?: number; copie?: object; id?: number; jeton?: boolean };

  async function ouvrir(o: Options = {}) {
    const instant = (minutes: number) => new Date(Date.now() + minutes * 60000).toISOString();
    const passation = {
      copieId: 5, examenId: 8, titre: 'Composition', matiere: 'Geographie', type: 'EXAMEN', eleve: 'Awa', matricule: 'M-1', consignes: 'Lisez bien',
      commenceeLe: instant(0), finPrevue: instant(60), maintenant: instant(0), statut: 'EN_COURS', sorties: 0, sortiesTolerees: 1,
      reactionSortie: 'AVERTIR', pleinEcran: false, bloquerCopier: true, filigrane: true, retourArriere: true, camera: false,
      cameraIntervalleSecondes: 30, codesProlongation: false, reponses: [], questions, ...o.passation
    };
    const etat: Record<string, unknown> = {
      statut: 'EN_COURS', finPrevue: passation.finPrevue, maintenant: instant(0), sorties: 0, remiseTardive: false, message: null, ...o.etat
    };
    if (o.jeton !== false) { localStorage.setItem('nova.eleve.jeton', 'essai'); }
    localStorage.setItem('nova.eleve.profil', JSON.stringify({ id: 77 }));
    const reglage = { reprise: o.reprise ?? 200, envoi: o.envoi ?? 200 };
    const envois: { url: string; corps: any }[] = [];
    const horsLigne = {
      ajouterAttente: jasmine.createSpy('ajouterAttente').and.resolveTo(undefined), attentes: jasmine.createSpy('attentes').and.resolveTo([]),
      retirerAttente: jasmine.createSpy('retirerAttente').and.resolveTo(undefined), recu: jasmine.createSpy('recu').and.resolveTo('RECU-1'),
      prolongation: jasmine.createSpy('prolongation').and.callFake(async (_s: string, _i: number, _e: unknown, code: string) => code === 'BON15' ? 15 : code === 'BON50' ? 50 : null),
      oublier: jasmine.createSpy('oublier').and.resolveTo(undefined), media: jasmine.createSpy('media').and.resolveTo(null)
    };
    const traiter = (r: HttpRequest<unknown>) => {
      const url = r.url.replace(/^.*\/public\/examen/, '');
      const reponse = (statut: number, corps: unknown) => statut === 200 ? of(new HttpResponse({ status: 200, body: corps }))
        : throwError(() => new HttpErrorResponse({ status: statut, error: { message: `Refus ${statut}` } }));
      if (r.method !== 'GET') { envois.push({ url, corps: r.body }); }
      if (/media/.test(url)) { return reponse(200, new Blob(['image'])); }
      if (/photo|fichier/.test(url)) { return reponse(reglage.envoi, null); }
      if (r.method === 'GET' && !/etat/.test(url)) { return reponse(reglage.reprise, passation); }
      if (/hors-ligne/.test(url)) { return reponse(reglage.envoi, { ...passation, copieId: 9 }); }
      return reponse(reglage.envoi, { ...etat, maintenant: instant(0) });
    };
    const id = o.id ?? 5;
    if (o.copie) {
      localStorage.setItem(`nova.eleve.copie.${id}`, JSON.stringify({ passation: { ...passation, copieId: id }, decalage: 0, reponses: {}, incidents: [], sorties: 0,
        position: 0, tempsQuestions: {}, questionsCloses: [], verrouillee: false, remise: null, entree: true, ...o.copie }));
    }
    TestBed.configureTestingModule({
      imports: [PassationEleve],
      providers: [provideRouter([]), { provide: HttpBackend, useValue: { handle: traiter } }, { provide: ExamenHorsLigneService, useValue: horsLigne },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: new Map([['copieId', String(id)]]) } } }]
    });
    const naviguer = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    const f = TestBed.createComponent(PassationEleve);
    const page = f.nativeElement as HTMLElement;
    document.body.appendChild(page);
    const stable = async () => { for (let i = 0; i < 4; i++) { f.detectChanges(); await new Promise((r) => setTimeout(r)); } f.detectChanges(); };
    await stable();
    const texte = () => (page.textContent ?? '').replace(/\s+/g, ' ');
    const cliquer = async (libelle: string) => {
      // La derniere fenetre ouverte est la derniere de la page.
      const b = [...page.querySelectorAll('button')].reverse().filter((x) => !x.disabled || libelle !== 'Descendre').find((x) => (x.getAttribute('aria-label') ?? x.textContent ?? '').trim().startsWith(libelle));
      if (!b) { throw new Error(`Bouton absent : ${libelle}`); }
      expect(b.disabled).withContext(libelle).toBeFalse();
      b.click();
      await stable();
    };
    const saisir = async (selecteur: string, valeur: string, evenement = 'input') => {
      const champ = page.querySelector<HTMLInputElement>(selecteur)!;
      champ.value = valeur;
      champ.dispatchEvent(new Event(evenement, { bubbles: true }));
      await stable();
    };
    const secondes = async (n: number, pas = 1000) => { for (let i = 0; i < n; i++) { decalageHorloge += pas; minuteries.forEach((m) => m()); await stable(); } };
    const signaler = async (cible: EventTarget, e: Event) => { cible.dispatchEvent(e); await stable(); return e.defaultPrevented; };
    /** Le lanceur d'essais ecoute aussi la fermeture de la page : on le met de cote le temps du signal. */
    const fermer = async () => {
      const autre = window.onbeforeunload;
      window.onbeforeunload = null;
      const retenu = await signaler(window, new Event('beforeunload', { cancelable: true }));
      window.onbeforeunload = autre;
      return retenu;
    };
    const locale = (n = id) => JSON.parse(localStorage.getItem(`nova.eleve.copie.${n}`) ?? 'null');
    const incidents = () => envois.flatMap((e) => e.corps?.incidents ?? []).map((i: any) => i.type + (i.detail ? ':' + i.detail : ''));
    return { f, page, texte, cliquer, saisir, secondes, signaler, fermer, locale, envois, incidents, horsLigne, naviguer, reglage, etat, stable, instant };
  }

  const masquer = (cache: boolean) => {
    Object.defineProperty(document, 'hidden', { configurable: true, get: () => cache });
    document.dispatchEvent(new Event('visibilitychange'));
  };
  afterEach(() => { delete (document as any).hidden; });

  it('presente les consignes, puis garde et envoie chaque type de reponse', async () => {
    const e = await ouvrir();
    expect(e.texte()).toContain('Geographie · 10 questions · temps restant');
    expect(e.texte()).toContain('Lisez bien');
    expect(e.texte()).toContain('1 toleree)');
    await e.cliquer('Entrer dans');
    expect(e.page.querySelectorAll('.filigrane span').length).toBe(48);
    e.page.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click();
    await e.stable();
    await e.cliquer('Suivante');
    for (const i of [0, 1, 0]) { e.page.querySelectorAll<HTMLInputElement>('input[type=checkbox]')[i].click(); await e.stable(); }
    expect(e.texte()).toContain('2 bonnes reponses');
    expect(e.page.querySelector('.en-images')).not.toBeNull();
    await e.cliquer('Suivante');
    await e.cliquer('Faux');
    await e.cliquer('Suivante');
    await e.saisir('input.saisie', 'le fleuve');
    await e.cliquer('Suivante');
    await e.saisir('input.saisie', '12,5');
    await e.cliquer('Suivante');
    await e.saisir('select', 'd1', 'change');
    await e.cliquer('Suivante');
    await e.cliquer('Descendre');
    expect(e.page.querySelector('.element-ordre')!.textContent).toContain('Second');
    await e.cliquer('Suivante');
    await e.saisir('input.trou', 'fleuve');
    await e.cliquer('Suivante');
    await e.saisir('textarea', 'un deux trois quatre');
    expect(e.texte()).toContain('4 mots sur 3 au plus');
    expect(e.page.querySelector('.depasse')).not.toBeNull();
    expect(e.texte()).toContain('9 / 10 repondues');
    await e.secondes(5);
    expect(e.envois.length).toBe(1);
    expect(e.envois[0].corps.reponses.map((r: any) => [r.questionId, r.valeur])).toEqual([[1, 'b'], [2, ['b']], [3, false], [4, 'le fleuve'],
      [5, '12,5'], [6, { g1: 'd1' }], [7, ['y', 'x']], [8, { t1: 'fleuve' }], [9, 'un deux trois quatre']]);
    expect(e.envois[0].corps.remettre).toBeFalse();
    expect(Object.values(e.locale().reponses).every((r: any) => r.envoyee)).toBeTrue();
    await e.secondes(5);
    expect(e.envois.length).toBe(1);
  });

  it('depose un fichier, et le garde sur l\'appareil sans reseau', async () => {
    const e = await ouvrir({ copie: { position: 9 } });
    const choisir = async (nom: string) => {
      const dt = new DataTransfer();
      dt.items.add(new File(['x'], nom));
      e.page.querySelector<HTMLInputElement>('input[type=file]')!.files = dt.files;
      e.page.querySelector('input[type=file]')!.dispatchEvent(new Event('change'));
      await e.stable();
    };
    await choisir('devoir.pdf');
    expect(e.envois[0].url).toContain('fichier');
    expect(e.texte()).toContain('✔ devoir.pdf');
    await e.signaler(window, new Event('offline'));
    expect(e.texte()).toContain('Hors ligne · reponses gardees');
    await choisir('suite.pdf');
    expect(e.horsLigne.ajouterAttente.calls.mostRecent().args[0]).toEqual(jasmine.objectContaining({ examenId: 8, type: 'FICHIER', questionId: 10, nom: 'suite.pdf' }));
    expect(e.texte()).toContain('sera envoye au retour de la connexion');
    e.horsLigne.attentes.and.resolveTo([{ id: 3, type: 'FICHIER', questionId: 10, contenu: new Blob(['x']), nom: 'suite.pdf', le: 'heure' }]);
    await e.signaler(window, new Event('online'));
    expect(e.horsLigne.retirerAttente).toHaveBeenCalledOnceWith(3);
    expect(e.incidents()).toEqual(['PERTE_RESEAU', 'RETOUR_RESEAU']);
    e.reglage.envoi = 400;
    await choisir('refuse.pdf');
    expect(e.texte()).toContain('Refus 400');
  });

  it('garde un fichier en attente quand l\'envoi echoue sans refus definitif', async () => {
    const e = await ouvrir({ copie: { position: 9 }, envoi: 503 });
    e.horsLigne.attentes.and.resolveTo([{ id: 3, type: 'FICHIER', questionId: 10, contenu: new Blob(['x']), le: 'heure' }]);
    await e.signaler(window, new Event('online'));
    expect(e.horsLigne.retirerAttente).not.toHaveBeenCalled();
    expect(e.texte()).toContain('Hors ligne');
    e.reglage.envoi = 413;
    await e.signaler(window, new Event('online'));
    expect(e.horsLigne.retirerAttente).toHaveBeenCalledOnceWith(3);
  });

  it('compte les sorties, avertit, puis bloque la copie', async () => {
    const e = await ouvrir({ copie: {}, passation: { reactionSortie: 'VERROUILLER' }, etat: { statut: 'VERROUILLEE' } });
    e.etat['statut'] = 'EN_COURS';
    masquer(true);
    await e.stable();
    expect(e.texte()).toContain('(1 sur 1 tolerees)');
    masquer(false);
    await e.stable();
    e.etat['statut'] = 'VERROUILLEE';
    masquer(true);
    await e.stable();
    expect(e.texte()).toContain('Copie bloquee');
    masquer(false);
    await e.stable();
    await e.secondes(5);
    expect(e.incidents()).toEqual(['SORTIE_ECRAN:Onglet ou application quittee', 'RETOUR', 'SORTIE_ECRAN:Onglet ou application quittee', 'RETOUR']);
    expect(e.locale().sorties).toBe(2);
    e.etat['statut'] = 'EN_COURS';
    e.etat['message'] = 'Copie debloquee';
    await e.secondes(5);
    expect(e.texte()).not.toContain('Copie bloquee');
    expect(e.texte()).toContain('Copie debloquee');
  });

  it('avertit au-dela de la limite, remet d\'office, ou laisse faire a l\'entrainement', async () => {
    for (const [cas, attendu] of [[{ sortiesTolerees: 0 }, 'depasse les 0 sorties'], [{ sortiesTolerees: 0, reactionSortie: 'SOUMETTRE' }, 'Remise en cours'],
      [{ type: 'ENTRAINEMENT', sortiesTolerees: 0 }, '0 / 10 repondues']] as const) {
      const e = await ouvrir({ copie: {}, passation: cas });
      masquer(true);
      await e.stable();
      expect(e.texte()).withContext(attendu).toContain(attendu);
      expect(e.envois.some((x) => x.corps.remettre && x.corps.auto && /Sorties/.test(x.corps.motif))).toBe(attendu === 'Remise en cours');
      masquer(false);
      TestBed.resetTestingModule();
      localStorage.clear();
    }
  });

  it('refuse et note les gestes interdits', async () => {
    const e = await ouvrir({ copie: {} });
    const bloque = (type: string) => e.signaler(document, new Event(type, { cancelable: true }));
    expect(await bloque('copy')).toBeTrue();
    expect(await bloque('cut')).toBeTrue();
    expect(await bloque('paste')).toBeTrue();
    expect(e.texte()).toContain('Le copier-coller est desactive');
    expect(await bloque('contextmenu')).toBeTrue();
    const touche = (key: string, options: object = {}) => e.signaler(document, new KeyboardEvent('keydown', { key, cancelable: true, ...options }));
    expect(await touche('c', { ctrlKey: true })).toBeTrue();
    expect(await touche('v', { ctrlKey: true })).toBeTrue();
    decalageHorloge += 4000;
    expect(await touche('F12')).toBeTrue();
    expect(await touche('a')).toBeFalse();
    await e.signaler(window, new Event('beforeprint'));
    await e.signaler(document, new KeyboardEvent('keyup', { key: 'PrintScreen' }));
    await e.secondes(5);
    expect(e.incidents()).toEqual(['COPIER', 'COPIER', 'COLLER', 'CLIC_DROIT', 'RACCOURCI:c', 'OUTILS_DEVELOPPEUR:F12', 'IMPRESSION', 'RACCOURCI:Impression ecran']);
    expect(await e.fermer()).toBeTrue();
  });

  it('laisse copier quand l\'examen le permet, et note la fenetre quittee', async () => {
    const e = await ouvrir({ copie: {}, passation: { bloquerCopier: false } });
    expect(await e.signaler(document, new Event('copy', { cancelable: true }))).toBeFalse();
    spyOn(document, 'hasFocus').and.returnValue(false);
    await e.signaler(window, new Event('blur'));
    await new Promise((r) => setTimeout(r, 450));
    await e.signaler(window, new Event('focus'));
    await e.secondes(5);
    expect(e.incidents()).toEqual(['SORTIE_ECRAN:Fenetre quittee', 'RETOUR']);
  });

  it('remet la copie a la demande de l\'eleve', async () => {
    const e = await ouvrir({ copie: {} });
    await e.cliquer('Remettre ma copie');
    expect(e.texte()).toContain('10 question(s) sans reponse');
    await e.cliquer('Continuer');
    expect(e.envois).toEqual([]);
    await e.cliquer('Remettre ma copie');
    e.etat['statut'] = 'REMISE';
    e.etat['remiseTardive'] = true;
    await e.cliquer('Remettre');
    expect(e.envois[0].corps).toEqual(jasmine.objectContaining({ remettre: true, auto: false }));
    expect(e.texte()).toContain('Copie remise');
    expect(e.texte()).toContain('arrivees apres la fin');
    expect(e.locale()).toBeNull();
    expect(e.horsLigne.oublier).toHaveBeenCalledOnceWith(8);
    expect(await e.fermer()).toBeFalse();
    await e.cliquer('Retour');
    expect(e.naviguer).toHaveBeenCalledWith(['/eleve/examens']);
  });

  it('annule la remise quand la copie est bloquee par le serveur', async () => {
    const e = await ouvrir({ copie: {}, etat: { statut: 'VERROUILLEE' } });
    await e.cliquer('Remettre ma copie');
    await e.cliquer('Remettre');
    expect(e.texte()).toContain('Copie bloquee');
    expect(e.locale().remise).toBeNull();
  });

  it('remet d\'office a la fin du temps', async () => {
    const e = await ouvrir({ copie: {} });
    await e.secondes(1, 56 * 60000);
    expect(e.page.querySelector('.chrono')!.className).toContain('urgent');
    await e.secondes(1, 5 * 60000);
    expect(e.envois[0].corps).toEqual(jasmine.objectContaining({ remettre: true, auto: true, motif: 'Temps ecoule' }));
  });

  it('laisse un delai pour un code du surveillant, puis remet', async () => {
    const e = await ouvrir({ copie: {}, passation: { codesProlongation: true } });
    await e.secondes(1, 61 * 60000);
    expect(e.texte()).toContain('Temps ecoule');
    expect(e.texte()).toContain('dans 120 s');
    expect(e.envois).toEqual([]);
    await e.cliquer('Saisir un code');
    await e.saisir('#code-prolongation', 'abc-12');
    e.etat['finPrevue'] = e.instant(15);
    e.page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await e.stable();
    expect(e.envois[0].corps.prolongations).toEqual(['ABC12']);
    expect(e.texte()).toContain('Code envoye');
    await e.secondes(1);
    expect(e.texte()).not.toContain('Temps ecoule');
    await e.cliquer('Code du surveillant');
    await e.saisir('#code-prolongation', 'ABC12');
    e.page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await e.stable();
    expect(e.texte()).toContain('deja ete utilise');
    await e.cliquer('Annuler');
    await e.secondes(1, 16 * 60000);
    await e.secondes(1, 121000);
    expect(e.envois.at(-1)!.corps).toEqual(jasmine.objectContaining({ remettre: true, auto: true }));
  });

  it('ferme une question a la fin de son temps et passe a la suivante', async () => {
    const e = await ouvrir({ copie: {}, passation: { questions: [question(1, 'REPONSE_COURTE', {}, { dureeSecondes: 3 }), question(2, 'VRAI_FAUX')], retourArriere: false } });
    await e.secondes(1);
    expect(e.texte()).toContain('⏱ 2 s');
    await e.secondes(2);
    expect(e.texte()).toContain('Question 2 / 2');
    expect(e.page.querySelectorAll('.numeros button')[0].className).toContain('close');
    expect((e.page.querySelectorAll('.numeros button')[0] as HTMLButtonElement).disabled).toBeTrue();
    await e.secondes(2);
    expect(e.incidents()).toEqual(['TEMPS_QUESTION_ECOULE:Question 1']);
  });

  it('commence sans reseau : code reconnu sur l\'appareil, recu signe, copie annoncee puis envoyee', async () => {
    const e = await ouvrir({ id: -8, envoi: 0, copie: { horsLigne: horsLigneCopie, reponses: { 3: { valeur: true, reponduLe: 'heure', envoyee: false } } } });
    const essayer = async (code: string) => {
      await e.saisir('#code-prolongation', code);
      e.page.querySelector('form')!.dispatchEvent(new Event('submit'));
      await e.stable();
    };
    const fin = e.locale().passation.finPrevue;
    await e.cliquer('Code du surveillant');
    await essayer('faux');
    expect(e.texte()).toContain('Code incorrect');
    await essayer('bon15');
    expect(e.texte()).toContain('15 minutes ajoutees');
    expect(new Date(e.locale().passation.finPrevue).getTime() - new Date(fin).getTime()).toBe(15 * 60000);
    await e.cliquer('Code du surveillant');
    await essayer('bon50');
    expect(e.texte()).toContain('60 minutes ont deja');
    await e.cliquer('Annuler');
    await e.cliquer('Remettre ma copie');
    await e.cliquer('Remettre');
    expect(e.texte()).toContain('Votre recu de remise : RECU-1');
    expect(e.horsLigne.recu.calls.mostRecent().args[1]).toMatch(/^recu:8:1:/);
    let export_: Blob | null = null;
    spyOn(URL, 'createObjectURL').and.callFake((b) => { export_ = b as Blob; return 'blob:essai'; });
    spyOn(HTMLAnchorElement.prototype, 'click');
    await e.cliquer('Enregistrer ma copie');
    const fichier = JSON.parse(await export_!.text());
    expect([fichier.examenId, fichier.eleveId, fichier.demarrage, fichier.lot.recu, fichier.lot.prolongations, fichier.lot.reponses]).toEqual(
      [8, 77, { commenceeLe: horsLigneCopie.commenceeLe, preuve: 'preuve', code: 'ACCES' }, 'RECU-1', ['BON15'], [{ questionId: 3, valeur: true, reponduLe: 'heure' }]]);
    e.reglage.envoi = 200;
    e.etat['statut'] = 'REMISE';
    e.envois.length = 0;
    await e.secondes(5);
    expect(e.naviguer).toHaveBeenCalledWith(['/eleve/passation', 9], { replaceUrl: true });
    expect(e.envois.length).toBe(2);
    expect(e.envois[1].corps).toEqual(jasmine.objectContaining({ remettre: true, recu: 'RECU-1', prolongations: ['BON15'] }));
    expect(e.texte()).toContain('Copie remise');
  });

  it('reagit aux refus du serveur a l\'ouverture', async () => {
    for (const [reprise, copie, attendu] of [[404, undefined, 'Refus 404'], [0, undefined, 'Pas de connexion internet'], [409, undefined, 'Copie remise'],
      [401, {}, 'Session expiree']] as const) {
      const e = await ouvrir({ reprise, copie });
      expect(e.texte()).withContext(String(reprise)).toContain(attendu);
      if (reprise === 401) {
        await e.cliquer('Me reconnecter');
        expect(e.naviguer).toHaveBeenCalledWith(['/eleve'], { queryParams: { code: '' } });
        expect(localStorage.getItem('nova.eleve.jeton')).toBeNull();
      }
      TestBed.resetTestingModule();
      localStorage.clear();
    }
    const e = await ouvrir({ jeton: false });
    expect(e.naviguer).toHaveBeenCalledWith(['/eleve'], { replaceUrl: true });
  });

  it('reprend les reponses du serveur et affiche les medias', async () => {
    const e = await ouvrir({ passation: { reponses: [{ questionId: 1, valeur: 'Lome', reponduLe: null }],
      questions: [question(1, 'REPONSE_COURTE', {}, { mediaNature: 'IMAGE' }), question(2, 'VRAI_FAUX')] } });
    await e.cliquer('Entrer dans');
    expect(e.page.querySelector<HTMLInputElement>('input.saisie')!.value).toBe('Lome');
    expect(e.page.querySelector<HTMLImageElement>('.media img')!.src).toContain('blob:');
    expect(e.texte()).toContain('1 / 2 repondues');
  });

  it('note une camera refusee, et l\'eteint a la remise', async () => {
    const camera = spyOn(navigator.mediaDevices, 'getUserMedia').and.rejectWith({ name: 'NotAllowedError' });
    const e = await ouvrir({ passation: { camera: true } });
    await e.cliquer('Entrer dans');
    expect(e.texte()).toContain('Camera refusee ou indisponible');
    const flux = document.createElement('canvas').captureStream();
    const arret = spyOn(flux.getTracks()[0], 'stop').and.callThrough();
    camera.and.resolveTo(flux);
    await e.cliquer('Reessayer');
    expect(e.texte()).not.toContain('Camera refusee');
    expect(document.querySelector('[aria-label="Votre camera"]')).not.toBeNull();
    e.etat['statut'] = 'REMISE';
    await e.cliquer('Remettre ma copie');
    await e.cliquer('Remettre');
    expect(e.incidents()).toEqual(['CAMERA_REFUSEE:NotAllowedError']);
    expect(arret).toHaveBeenCalled();
    expect(document.querySelector('[aria-label="Votre camera"]')).toBeNull();
  });

  it('demande de revenir en plein ecran', async () => {
    const e = await ouvrir({ copie: {}, passation: { pleinEcran: true, sortiesTolerees: 3 } });
    await e.signaler(document, new Event('fullscreenchange'));
    expect(e.texte()).toContain(document.fullscreenEnabled ? 'Vous avez quitte le plein ecran' : '0 / 10 repondues');
  });
});
