import { TestBed } from '@angular/core/testing';
import { ouvrirPage } from '../../../testing/page-essai';
import { EditionExamen } from './edition-examen';

/** La preparation d'un examen vue de l'exterieur : ce qu'elle montre et ce qui part au serveur. */
describe('EditionExamen', () => {
  const local = (s: string) => new Date(s).toISOString();
  const question = (id: number, type: string, donnees: object, autres: object = {}) => ({ id, type, enonce: `Enonce ${id}`, points: 2, donnees, ...autres });
  const questions = [
    question(1, 'QCM_UNIQUE', { choix: [{ id: 'a', texte: 'Lome' }, { id: 'b', texte: '', image: 'data:,' }], bonnes: ['b'] }, { dureeSecondes: 30 }),
    question(2, 'QCM_MULTIPLE', { choix: [{ id: 'a', texte: 'Un' }, { id: 'b', texte: 'Deux' }], bonnes: ['a', 'b'], partiel: true }),
    question(3, 'VRAI_FAUX', { bonne: true }),
    question(4, 'REPONSE_COURTE', { acceptees: ['oui', 'ok'], sensibleCasse: true }),
    question(5, 'NUMERIQUE', { valeur: 12, tolerance: 1, unite: 'kg' }),
    question(6, 'APPARIEMENT', { paires: [{ id: '1', gauche: 'Togo', droite: 'Lome' }] }),
    question(7, 'ORDRE', { elements: [{ id: 'a', texte: 'Un' }, { id: 'b', texte: 'Deux' }] }),
    question(8, 'TEXTE_A_TROUS', { texte: 'Le [[1]]', trous: [{ id: '1', acceptees: ['fleuve', 'Mono'] }], sensibleCasse: false }),
    question(9, 'REDACTION', { motsMax: 100 }, { mediaNature: 'IMAGE', mediaNom: 'carte.png' }),
    question(10, 'FICHIER', { extensions: ['pdf', 'png'] })
  ];
  const detail = (autres: object = {}, resume: object = {}) => ({
    resume: { id: 7, etablissementId: 2, matiereId: 3, periodeId: 5, classes: [{ id: 4, nom: '6e A' }], titre: 'Composition', type: 'EXAMEN', phase: 'BROUILLON', statut: 'BROUILLON',
      debut: local('2026-12-30T08:00'), fin: local('2026-12-30T12:00'), dureeMinutes: 60, noteSur: 20, questions: 10, totalPoints: 20, auteur: 'Awa', remises: 2, aCorriger: 1, peutModifier: true, ...resume },
    consignes: null, coefficient: 2, codeAcces: 'ABC', melangerQuestions: true, melangerReponses: false, retourArriere: true, pleinEcran: true, bloquerCopier: true, filigrane: false,
    reactionSortie: 'AVERTIR', sortiesTolerees: 3, camera: true, cameraIntervalleSecondes: 60, tiersTempsPourcent: 33, entreeQr: false, anonymat: false, doubleCorrection: true,
    ecartArbitrage: 2, certificat: true, seuilCertificat: null, intituleCertificat: null, inscriptionPublique: false, fraisInscription: null, placesMax: null, questionsFigees: false, questions, ...autres });

  async function ouvrir(id: string, d = detail()) {
    const donnees = { import: { creees: 2, erreurs: [] as object[] } };
    const e = await ouvrirPage(EditionExamen, { route: { id }, memoire: { 'nova.examen.etablissement': '2' }, repondre: (url, r) => {
      if (url.endsWith('/structure')) { return { matieres: [{ id: 3, nom: 'Geographie' }], classes: [{ id: 4, nom: '6e A', actif: true }, { id: 6, nom: '5e B', actif: true }, { id: 9, nom: 'Ancienne', actif: false }],
        annees: [{ id: 1, libelle: '2026', periodes: [{ id: 5, libelle: 'Trimestre 1' }] }] }; }
      if (url.endsWith('/code-acces')) { return { code: 'NEUF' }; }
      if (url.endsWith('/suivi')) { return { attendus: 30, commences: 12 }; }
      if (/import/.test(url) && r.method === 'POST') { return donnees.import; }
      if (/media$|modele/.test(url) && r.method === 'GET') { return new Blob(['x']); }
      return /questions/.test(url) ? {} : d;
    } });
    return { ...e, donnees };
  }
  const poste = '/examen/examens/7/questions';

  it('cree un examen, une fois la matiere et une classe choisies', async () => {
    const e = await ouvrir('nouveau');
    expect(e.texte()).toContain('Creez l\'examen pour ajouter ses questions.');
    expect(e.texte()).not.toContain('Ancienne');
    await e.saisir('#x-titre', 'Concours');
    await e.valider();
    expect(e.texte()).toContain('Choisissez la matiere, au moins une classe');
    await e.choisir('#x-type', 'Concours');
    await e.choisir('#x-mat', 'Geographie');
    await e.choisir('#x-per', '2026 · Trimestre 1');
    await e.saisir('#x-deb', '2026-12-30T08:00');
    await e.saisir('#x-fin', '2026-12-30T10:00');
    await e.cocher('.choix-classes input, label input[type=checkbox]:not([name])');
    await e.cocher('input[name=publique]');
    await e.saisir('#x-frais', '500');
    await e.cliquer('Generer');
    await e.valider();
    expect(e.partis()).toEqual([['POST /examen/examens', jasmine.objectContaining({ etablissementId: 2, titre: 'Concours', type: 'CONCOURS', matiereId: 3, periodeId: 5, classes: [6],
      debut: local('2026-12-30T08:00'), fin: local('2026-12-30T10:00'), codeAcces: 'NEUF', inscriptionPublique: true, fraisInscription: 500, placesMax: null, dureeMinutes: 60 })]]);
    expect(e.texte()).toContain('Examen cree : ajoutez maintenant ses questions.');
    expect(e.naviguer).toHaveBeenCalledWith(['/examen/examens', 7], { replaceUrl: true });
  });

  it('montre les questions avec leur bonne reponse et enregistre les reglages', async () => {
    const e = await ouvrir('7');
    expect(e.texte()).toContain('10 question(s) · 20 points · note sur 20');
    expect(e.texte().match(/✔ [^✔]*?(?=Modifier|📎)/g)!.map((x) => x.replace(/ ?(📎.*)?$/, ''))).toEqual(['✔ Image B', '✔ Un ; Deux', '✔ Vrai', '✔ oui / ok', '✔ 12 kg (± 1)', '✔ Togo → Lome',
      '✔ Un → Deux', '✔ [1] fleuve / Mono', '✔ 100 mots au plus · correction a la main', '✔ pdf, png · correction a la main']);
    expect(e.page.querySelectorAll('img[alt="Choix B"]').length).toBe(1);
    await e.saisir('#x-seuil', '12');
    await e.valider();
    expect(e.partis()).toEqual([['PUT /examen/examens/7', jasmine.objectContaining({ titre: 'Composition', classes: [4], coefficient: 2, camera: true, seuilCertificat: 12, inscriptionPublique: false,
      debut: local('2026-12-30T08:00') })]]);
    expect(e.partis()).toEqual([]);
    expect(e.texte()).toContain('Reglages enregistres.');
    e.reglage.refus = /PUT/;
    await e.valider();
    expect(e.texte()).toContain('Refus du serveur');
  });

  it('modifie une question de chaque type sans rien perdre', async () => {
    const e = await ouvrir('7');
    const boutons = () => [...e.page.querySelectorAll<HTMLButtonElement>('aside button, .questions button')].filter((b) => b.textContent!.trim() === 'Modifier');
    expect(boutons().length).toBe(10);
    for (let i = 0; i < 10; i++) {
      boutons()[i].click();
      await e.stable();
      e.champ('#q-enonce').closest('form')!.dispatchEvent(new Event('submit'));
      await e.stable();
    }
    const corps = e.partis();
    expect(corps.map((c) => c[0])).toEqual(questions.map((q) => `PUT ${poste}/${q.id}`));
    expect(corps.map((c: any) => c[1].donnees)).toEqual([{ ...questions[0].donnees, partiel: false }, ...questions.slice(1).map((q) => q.donnees)] as any);
    expect((corps[0] as any)[1]).toEqual(jasmine.objectContaining({ type: 'QCM_UNIQUE', enonce: 'Enonce 1', points: 2, dureeSecondes: 30, explication: null }));
  });

  it('compose de nouvelles questions', async () => {
    const e = await ouvrir('7');
    const enregistrer = async () => { e.champ('#q-enonce').closest('form')!.dispatchEvent(new Event('submit')); await e.stable(); return (e.partis()[0] as any)[1]; };
    const remplir = async (dans: string, valeurs: string[]) => {
      const champs = [...e.page.querySelectorAll<HTMLInputElement>(dans)];
      valeurs.forEach((v, i) => { champs[i].value = v; champs[i].dispatchEvent(new Event('input')); });
      await e.stable();
    };
    await e.cliquer('Choix unique');
    await remplir('app-modale input:not([id]):not([type=radio]):not([type=file]):not([type=checkbox])', ['Lome', 'Kara', 'Sokode', 'Dapaong']);
    await e.cliquer('+ Choix');
    await e.cliquer('Retirer');
    await e.cocher('input[aria-label="Bonne reponse 2"]');
    expect((await enregistrer()).donnees).toEqual({ choix: [{ id: 'a', texte: 'Lome' }, { id: 'b', texte: 'Kara' }, { id: 'c', texte: 'Sokode' }, { id: 'd', texte: 'Dapaong' }], bonnes: ['b'], partiel: false });
    await e.cliquer('Remettre en ordre');
    await remplir('app-modale input:not([id]):not([type=radio]):not([type=file]):not([type=checkbox])', ['Un', 'Deux', 'Trois']);
    await e.cliquer('Monter', e.page.querySelector('app-modale')!);
    expect((await enregistrer()).donnees.elements.map((x: any) => x.texte)).toEqual(['Un', 'Trois', 'Deux']);
    await e.cliquer('Texte a trous');
    await e.saisir('#q-texte', 'Le');
    await e.cliquer('+ Trou');
    expect(e.champ('#q-texte').value).toBe('Le [[1]]');
    await e.saisir('app-modale input:not([id]):not([type=radio]):not([type=file]):not([type=checkbox])', 'Mono | mono');
    expect((await enregistrer()).donnees).toEqual({ texte: 'Le [[1]]', sensibleCasse: false, trous: [{ id: '1', acceptees: ['Mono', 'mono'] }] });
  });

  it('ordonne, illustre et supprime les questions', async () => {
    const e = await ouvrir('7');
    const articles = () => [...e.page.querySelectorAll<HTMLButtonElement>('button[aria-label=Descendre]')];
    articles()[0].click();
    await e.stable();
    await e.deposer('input[type=file][accept^="image/*,audio"]', 'plan.png');
    await e.cliquer('carte.png');
    expect(e.page.querySelector('img[alt="Media de la question"]')).not.toBeNull();
    await e.cliquer('Fermer');
    await e.cliquer('retirer');
    await e.cliquer('Supprimer', e.page.querySelector('aside') ?? e.page);
    await e.cliquer('Supprimer', e.page.querySelector('app-modale')!);
    await e.cliquer('Supprimer', e.page.querySelector('form')!);
    await e.cliquer('Supprimer', e.page.querySelector('app-modale')!);
    expect(e.partis().map((x) => x[0])).toEqual([`PUT ${poste}/ordre`, `POST ${poste}/10/media`, `DELETE ${poste}/9/media`, `DELETE ${poste}/10`, 'DELETE /examen/examens/7']);
    expect(e.naviguer).toHaveBeenCalledWith(['/examen/examens']);
  });

  it('importe des questions depuis Excel', async () => {
    const e = await ouvrir('7');
    await e.deposer('input[accept=".xlsx,.csv"]', 'q.xlsx');
    expect(e.texte()).toContain('2 question(s) importee(s).');
    e.donnees.import = { creees: 0, erreurs: [{ ligne: 3, message: 'Type inconnu' }] };
    await e.deposer('input[accept=".xlsx,.csv"]', 'q.xlsx');
    expect(e.texte()).toContain('Ligne 3 : Type inconnu');
    expect(e.partis().map((x) => x[0])).toEqual([`POST ${poste}/import`, `POST ${poste}/import`]);
  });

  it('publie, clot et rouvre en disant ce que cela change', async () => {
    let e = await ouvrir('7');
    const confirmer = spyOn((await import('../../../core/operation/operation.service')).OperationService.prototype, 'confirmer').and.resolveTo(true);
    await e.cliquer('Publier');
    expect(confirmer.calls.mostRecent().args[0].message).toContain('Composition (10 question(s), 20 points) apparaitra dans l\'espace des eleves de 6e A');
    expect(e.partis().map((x) => x[0])).toEqual(['POST /examen/examens/7/statut?statut=PUBLIE']);
    expect(e.texte()).toContain('Examen publie');
    TestBed.resetTestingModule();
    e = await ouvrir('7', detail({ questionsFigees: true }, { statut: 'PUBLIE', phase: 'OUVERT' }));
    expect(e.texte()).toContain('Figees : des eleves ont compose.');
    expect(e.bouton('Remettre en brouillon')).toBeUndefined();
    await e.cliquer('Clore');
    expect(confirmer.calls.mostRecent().args[0].message).toContain('18 eleve(s) n\'ont pas encore commence');
    confirmer.and.resolveTo(false);
    await e.cliquer('Clore');
    expect(e.partis().map((x) => x[0])).toEqual(['POST /examen/examens/7/statut?statut=CLOS']);
  });
});
