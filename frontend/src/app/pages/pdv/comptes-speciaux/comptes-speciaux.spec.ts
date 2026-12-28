import { ouvrirPage } from '../../../testing/page-essai';
import { ComptesSpeciauxPdv } from './comptes-speciaux';

/** L'ecran des produits finances vu de l'exterieur : ce qu'il montre et ce qui part au serveur. */
describe('ComptesSpeciauxPdv', () => {
  const situation = { solde: 50000, valeurStock: 20000, capital: 70000, apports: 80000, coutVentes: 0, stockRepris: 0, achats: 0, pertes: 0, retraits: 0,
    stockRendu: 0, commandesEnCours: 0, soldeApresCommandes: 50000 };
  const compte = { id: 4, nom: 'Ciment', note: 'Accord', ouvertLe: '2026-12-01', actif: true, produits: 2, categories: 1, situation,
    financeurs: [{ associeId: 1, nom: 'Awa', tauxFinancement: 60 }] };
  const retrait = (id: number, statut: string, autres: object = {}) => ({ id, numero: `R-${id}`, compteId: 4, type: 'RETRAIT', typeLibelle: 'Retrait', associeId: 1,
    associeNom: 'Awa', montantDemande: 5000, montant: 5000, statut, demandeParNom: 'Kofi', demandeLe: '2026-12-02', ...autres });
  const detail = { compte, historique: [], releve: [],
    perimetre: [{ id: 1, articleId: 11, articleNom: 'Cimtogo' }, { id: 2, categorieId: 21, categorieNom: 'Liants' }],
    parts: [{ associeId: 1, nom: 'Awa', tauxFinancement: 60, apporte: 48000, attendu: 50000, ecart: -2000, partCapital: 42000, avoir: 60000 },
      { associeId: null, nom: 'Entreprise', tauxFinancement: 40, apporte: 32000, attendu: 30000, ecart: 2000, partCapital: 28000, avoir: 30000 }],
    retraits: [retrait(8, 'DEMANDE'), retrait(9, 'VALIDE', { source: 'BANQUE', reference: 'V-1' })] };

  const ouvrir = (roles?: string[], coffres = true) => ouvrirPage(ComptesSpeciauxPdv, { roles, repondre: (url, r) => {
    const u = url.replace('/pdv/comptes-speciaux', '');
    if (r.method !== 'GET') {
      if (/validation|refus|annulation/.test(u)) { return retrait(8, 'VALIDE'); }
      if (/retraits$/.test(u)) { return retrait(12, 'DEMANDE'); }
      return url === '/pdv/apports' ? { id: 3, numero: 'AP-3' } : /activation|\/4$/.test(u) ? compte : detail;
    }
    if (u === '') { return [compte, { ...compte, id: 5, nom: 'Peinture', actif: false, financeurs: [] }]; }
    if (u === '/4') { return detail; }
    if (u.startsWith('/apercu')) { return { nomPropose: 'Fer', produits: 3, valeurStock: 90001 }; }
    if (u === '/retraits/formulaire') { return { circuitActif: true, coffres: [{ id: 6, libelle: 'Coffre Ama' }] }; }
    if (url === '/pdv/apports/formulaire') { return { associes: [], sessions: coffres ? [{ id: 20, libelle: 'Caisse 1' }] : [], coffres: coffres ? [{ id: 6, libelle: 'Coffre Ama' }] : [], circuitActif: true, comptesSpeciaux: [] }; }
    return { associes: [{ id: 1, libelle: 'Awa' }, { id: 2, libelle: 'Yao' }], articles: [{ id: 11, libelle: 'Cimtogo' }, { id: 12, libelle: 'Fer 8' }],
      categories: [{ id: 21, libelle: 'Liants' }, { id: 22, libelle: 'Fers' }] };
  } });

  it('montre les comptes, leurs totaux et le detail', async () => {
    const e = await ouvrir();
    expect(e.texte()).toContain('Soldes des comptes100 000 F');
    expect(e.texte()).toContain('Awa 60 %, entreprise 40 %');
    expect(e.texte()).toContain('Aucun financeur');
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    expect(e.texte()).toContain('Compte Ciment');
    expect(e.texte()).not.toContain('Part du capital');
    await e.cliquer('Voir le detail');
    expect(e.texte()).toContain('+2 000');
    await e.cliquer('Actualiser');
    expect(e.lectures.filter((x) => x.endsWith('/4')).length).toBe(2);
    e.reglage.refus = /GET .*speciaux$/;
    await e.cliquer('Actualiser');
    expect(e.texte()).toContain('Refus du serveur');
  });

  it('cree un compte avec l\'assistant', async () => {
    const e = await ouvrir();
    await e.cliquer('+ Nouveau compte');
    await e.cliquer('Creer le compte');
    expect(e.texte()).toContain('Choisissez au moins une categorie');
    await e.choisir('app-select-recherche select', 'Fer 8');
    expect(e.champ('#nomAssistant').value).toBe('Fer');
    expect(e.texte()).toContain('3 produit(s) · stock en magasin 90 001 F');
    await e.cliquer('Creer le compte');
    expect(e.texte()).toContain('Indiquez au moins un financeur');
    await e.choisir('select[aria-label=Associe]', 'Awa');
    await e.saisir('input[aria-label="Taux de financement"]', '50');
    await e.cocher('input[name=aRepartir]');
    expect(e.champ('#aMontant1').value.replace(/\D/g, '')).toBe('45001');
    expect(e.champ('#aMontantE').value.replace(/\D/g, '')).toBe('45000');
    await e.cliquer('+ Ajouter un financeur');
    await e.choisir('select[aria-label=Associe]', 'Awa');
    await e.saisir('input[aria-label="Taux de financement"]', '60');
    await e.cliquer('Creer le compte');
    expect(e.texte()).toContain('Un associe figure deux fois.');
    await e.choisir('select[aria-label=Associe]', 'Yao');
    await e.cliquer('Creer le compte');
    expect(e.texte()).toContain('Les taux de financement depassent 100 %.');
    await e.saisir('input[aria-label="Taux de financement"]', '20');
    await e.cocher('input[name=aMargeDifferente]');
    await e.saisir('input[aria-label^="Part de marge"]', '80');
    await e.cliquer('Creer le compte');
    expect(e.texte()).toContain('Les parts de marge depassent 100 %.');
    await e.saisir('input[aria-label^="Part de marge"]', '10');
    await e.saisir('#aMontant2', '100');
    expect(e.texte()).toContain('Total72 101 F');
    await e.cliquer('Repartir selon les taux');
    await e.cliquer('Creer le compte');
    expect(e.partis()).toEqual([['POST /pdv/comptes-speciaux/assistant', { nom: 'Fer', articleIds: [12], categorieIds: [],
      financeurs: [{ associeId: 1, tauxFinancement: 50, tauxMarge: null }, { associeId: 2, tauxFinancement: 20, tauxMarge: 10 }], marges: true,
      apportsStock: [{ associeId: 1, montant: 45001 }, { associeId: 2, montant: 18000 }, { associeId: null, montant: 27000 }] }]]);
    expect(e.texte()).toContain('Compte Ciment cree, avec les parts de marge des financeurs.');
  });

  it('change les produits et les financeurs d\'un compte', async () => {
    const e = await ouvrir();
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    await e.cliquer('Produits du compte');
    await e.cliquer('Retirer');
    await e.choisir('app-select-recherche select', 'Fer 8');
    await e.cliquer('Enregistrer');
    expect(e.partis()).toEqual([['PUT /pdv/comptes-speciaux/4/perimetre', { articleIds: [12], categorieIds: [21] }]]);
    await e.cliquer('Modifier');
    expect(e.texte()).toContain('Part de l\'entreprise : 40 %');
    await e.cliquer('+ Ajouter un financeur');
    await e.saisir('input[aria-label="Taux de financement"]', '50');
    expect(e.texte()).toContain('Part de l\'entreprise : -10 %');
    await e.cliquer('Enregistrer');
    expect(e.texte()).toContain('Chaque ligne demande un associe');
    await e.choisir('select[aria-label=Associe]', 'Yao');
    await e.cliquer('Enregistrer');
    expect(e.texte()).toContain('Les taux de financement depassent 100 %.');
    await e.saisir('input[aria-label="Taux de financement"]', '30');
    await e.cocher('input[name=marges]');
    await e.cliquer('Enregistrer');
    expect(e.partis()).toEqual([['PUT /pdv/comptes-speciaux/4/financeurs', { marges: false, financeurs: [
      { associeId: 1, tauxFinancement: 60, tauxMarge: null }, { associeId: 2, tauxFinancement: 30, tauxMarge: null }] }]]);
    expect(e.texte()).toContain('Financeurs enregistres.');
  });

  it('renomme et ferme un compte', async () => {
    const e = await ouvrir();
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    await e.cliquer('Renommer');
    await e.saisir('#nomCompte', ' ');
    await e.valider();
    expect(e.texte()).toContain('Donnez un nom au compte');
    await e.saisir('#nomCompte', 'Ciments');
    e.reglage.refus = /PUT/;
    await e.valider();
    expect(e.texte()).toContain('Refus du serveur');
    e.reglage.refus = null;
    await e.valider();
    await e.cliquer('Fermer le compte');
    expect(e.partis().slice(1)).toEqual([['PUT /pdv/comptes-speciaux/4', { nom: 'Ciments', note: 'Accord' }], ['POST /pdv/comptes-speciaux/4/activation?actif=false', {}]]);
    expect(e.texte()).toContain('Compte Ciment ferme.');
  });

  it('ajoute de l\'argent, arrive ou deja la', async () => {
    const e = await ouvrir();
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    await e.cliquer('+ Ajouter de l\'argent');
    await e.valider();
    expect(e.texte()).toContain('Indiquez le montant.');
    await e.saisir('#montantArgent', '7000');
    await e.choisir('#destinationArgent', 'Coffre');
    await e.saisir('#referenceArgent', ' B-1 ');
    await e.saisir('#dateArgent', '2026-12-20');
    await e.valider();
    await e.cliquer('+ Ajouter de l\'argent');
    await e.saisir('#montantArgent', '800');
    await e.choisir('#apporteurArgent', 'L\'entreprise');
    await e.saisir('#libelleArgent', 'Avance');
    await e.valider();
    expect(e.partis()).toEqual([['POST /pdv/apports', { associeId: 1, apporteurNom: null, montant: 7000, dateApport: '2026-12-20', modeVersement: 'VIREMENT', reference: 'B-1',
      destination: 'COFFRE', sessionId: null, coffreId: 6, observations: null, compteSpecialId: 4 }],
      ['POST /pdv/comptes-speciaux/4/ecritures', { type: 'AFFECTATION', associeId: null, montant: 800, libelle: 'Avance' }]]);
  });

  it('refuse la caisse ou le coffre quand il n\'y en a pas', async () => {
    const e = await ouvrir(undefined, false);
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    await e.cliquer('+ Ajouter de l\'argent');
    await e.saisir('#montantArgent', '7000');
    await e.choisir('#destinationArgent', 'Une caisse');
    await e.valider();
    expect(e.texte()).toContain('Aucune caisse ouverte');
    await e.choisir('#destinationArgent', 'Coffre');
    await e.valider();
    expect(e.texte()).toContain('Choisissez le coffre.');
    expect(e.partis()).toEqual([]);
  });

  it('demande, valide, refuse et annule un retrait', async () => {
    const e = await ouvrir();
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    await e.cliquer('Retrait');
    expect(e.texte()).toContain('jusqu\'a 50 000 F');
    await e.valider();
    expect(e.texte()).toContain('Indiquez le montant du retrait.');
    await e.saisir('#montantRetrait', '900');
    await e.saisir('#motifRetrait', 'Besoin');
    await e.valider();
    expect(e.texte()).toContain('Demande R-12 enregistree');
    await e.cliquer('Depart');
    await e.valider();
    await e.cliquer('Valider');
    await e.valider();
    expect(e.texte()).toContain('Indiquez la reference du versement');
    await e.choisir('#sourceVersement', 'Coffre');
    await e.saisir('#referenceVersement', 'V-9');
    await e.saisir('#dateVersement', '2026-12-21');
    await e.valider();
    expect(e.texte()).toContain('verses a Awa.');
    await e.cliquer('Refuser');
    await e.cliquer('Confirmer');
    expect(e.texte()).toContain('Indiquez le motif.');
    await e.saisir('#motifRetraitAction', 'Trop tot');
    await e.cliquer('Confirmer');
    await e.cliquer('Annuler');
    expect(e.texte()).toContain('Le versement est annule');
    await e.saisir('#motifRetraitAction', 'Erreur');
    await e.cliquer('Confirmer');
    const base = '/pdv/comptes-speciaux';
    expect(e.partis()).toEqual([[`POST ${base}/4/retraits`, { associeId: 1, type: 'RETRAIT', montant: 900, motif: 'Besoin' }],
      [`POST ${base}/4/retraits`, { associeId: 1, type: 'DEPART', montant: null, motif: null }],
      [`POST ${base}/retraits/8/validation`, { source: 'COFFRE', coffreId: 6, banque: null, reference: 'V-9', dateVersement: '2026-12-21' }],
      [`POST ${base}/retraits/8/refus`, { motif: 'Trop tot' }], [`POST ${base}/retraits/9/annulation`, { motif: 'Erreur' }]]);
  });

  it('laisse le gerant consulter et demander, sans modifier', async () => {
    const e = await ouvrir(['GERANT']);
    await e.cliquer('Voir', e.page.querySelector('tbody tr')!);
    for (const b of ['+ Nouveau compte', 'Renommer', 'Modifier', 'Valider', 'Refuser']) { expect(e.bouton(b)).withContext(b).toBeUndefined(); }
    expect(e.bouton('Retrait')).toBeDefined();
  });
});
