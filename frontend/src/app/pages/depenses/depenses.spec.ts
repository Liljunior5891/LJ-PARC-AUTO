import { ouvrirPage } from '../../testing/page-essai';
import { Depenses } from './depenses';

/** L'ecran des depenses du parc vu de l'exterieur : ce qu'il montre et ce qui part au serveur. */
describe('Depenses', () => {
  const depense = (id: number, statut: string, autres: object = {}) => ({ id, numero: `D-${id}`, dateDepense: '2026-12-10', camionImmatriculation: 'TG-1', categorieLibelle: 'Entretien',
    sousCategorieLibelle: 'Vidange', libelle: `Achat ${id}`, montant: 5000, statut, resteDu: 0, regle: 0, ...autres });
  const mois = { recurrenteId: 4, periode: '2026-12', periodeLibelle: 'decembre 2026', libelle: 'Loyer', cible: 'Charge generale', echeance: '2026-12-05', montant: 90000, enRetard: true, fournisseurNom: 'Bailleur' };
  const modele = { id: 4, libelle: 'Loyer', categorieChargeId: 2, categorieChargeNom: 'Locaux', montant: 90000, jourEcheance: 5, debut: '2026-01', actif: true, paiements: 0 };

  const ouvrir = (roles = ['ADMIN'], requete: Record<string, string> = {}) => ouvrirPage(Depenses, { roles, requete, auth: { peutGererParc: () => roles[0] !== 'LECTEUR' }, repondre: (url, r) => {
    if (r.method !== 'GET') {
      if (/reglages/.test(url)) { return r.body; }
      if (/recurrentes$|recurrentes\/4$/.test(url)) { return modele; }
      return /categories/.test(url) ? { id: 3, nom: 'Eau' } : depense(1, 'VALIDEE');
    }
    if (/repartition\/charges/.test(url)) { return [{ categorieId: 2, categorie: 'Locaux', icone: 'L', total: 90000, nombre: 1 }]; }
    if (/repartition/.test(url)) { return url.includes('2026-12-01') ? [{ categorie: 'ENTRETIEN', libelle: 'Entretien', total: 30000, nombre: 3 }, { categorie: 'CHARGE_GENERALE', libelle: 'Charges', total: 90000, nombre: 1 }]
      : [{ categorie: 'ENTRETIEN', libelle: 'Entretien', total: 60000, nombre: 2 }]; }
    if (/natures/.test(url)) { return { ENTRETIEN: [{ valeur: 'VIDANGE', libelle: 'Vidange' }], CARBURANT: [{ valeur: 'GASOIL', libelle: 'Gasoil' }] }; }
    if (/a-valider/.test(url)) { return [depense(2, 'ATTENTE_ADMIN')]; }
    if (/a-payer/.test(url)) { return [mois]; }
    if (/recurrentes/.test(url)) { return [modele]; }
    if (/categories/.test(url)) { return [{ id: 2, nom: 'Locaux', icone: 'L', actif: true, depenses: 1 }, { id: 3, nom: 'Eau', actif: true, depenses: 0 }]; }
    if (/reglages/.test(url)) { return { validationDepenses: false }; }
    if (/fournisseurs/.test(url)) { return [{ id: 7, nom: 'Bailleur', actif: true }]; }
    if (/justificatif/.test(url)) { return new Blob(['x']); }
    if (/camions/.test(url)) { return { content: [{ id: 1, immatriculation: 'TG-1' }, { id: 5, immatriculation: 'TG-5' }] }; }
    if (/depenses\?/.test(url)) { const p = Number(/page=(\d+)/.exec(url)?.[1] ?? 0); return { content: [depense(1 + p * 10, 'VALIDEE', { justificatifJoint: p === 0, justificatifNom: 'recu.pdf' })], number: p, totalPages: 2, totalElements: 2, last: p === 1 }; }
    return [];
  } });

  it('montre la liste, ses totaux et la suite', async () => {
    const e = await ouvrir();
    expect(e.texte()).toContain('D-1');
    const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    const auj = new Date();
    expect(e.lectures[0]).toContain(`debut=${iso(auj).slice(0, 8)}01&fin=${iso(auj)}`);
    const avant = new Date(auj.getFullYear(), auj.getMonth(), 0);
    expect(e.lectures.filter((x) => /repartition\?/.test(x))[1]).toContain(`fin=${iso(avant)}`);
    await e.choisir('select[aria-label=Vehicule]', 'TG-5');
    expect(e.lectures.some((x) => /depenses\?.*camionId=5/.test(x))).toBeTrue();
    await e.choisir('select[aria-label=Type]', 'Charges generales');
    expect(e.lectures.filter((x) => /depenses\?/.test(x)).at(-1)).not.toContain('camionId');
    await e.choisir('select[aria-label=Statut]', 'Annulees');
    expect(e.lectures.filter((x) => /depenses\?/.test(x)).at(-1)).toContain('statut=ANNULEE');
    e.reglage.refus = /GET .*depenses\?/;
    await e.choisir('select[aria-label=Statut]', 'Validees');
    expect(e.texte()).toContain('Chargement des depenses impossible.');
  });

  it('ouvre une depense : piece, annulation', async () => {
    const e = await ouvrir();
    const fenetre = spyOn(window, 'open').and.returnValue(null);
    const ligne = () => { e.page.querySelector<HTMLElement>('tbody tr')!.click(); return e.stable(); };
    await ligne();
    await e.cliquer('📎 recu.pdf');
    expect(fenetre).toHaveBeenCalled();
    await e.cliquer('Annuler la depense');
    expect(e.bouton('Annuler la depense')!.disabled).toBeTrue();
    await e.saisir('#motif-annulation', ' Doublon ');
    e.reglage.refus = /annulation/;
    await e.valider();
    expect(e.texte()).toContain('Refus du serveur');
    e.reglage.refus = null;
    await e.valider();
    expect(e.texte()).toContain('Depense D-1 annulee');
    expect(e.partis().at(-1)).toEqual(['POST /depenses/1/annulation', { motif: 'Doublon' }]);
  });

  it('approuve, refuse et regle la validation', async () => {
    const e = await ouvrir(['ADMIN'], { aValider: '1' });
    await e.cliquer('Approuver');
    expect(e.texte()).toContain('Depense D-1 approuvee');
    await e.cliquer('Refuser');
    await e.saisir('#motif-refus', 'Trop cher');
    await e.valider();
    expect(e.texte()).toContain('Depense D-1 refusee.');
    e.page.querySelectorAll<HTMLElement>('tbody td')[1].click();
    await e.stable();
    await e.deposer('app-modale input[type=file]', 'recu.pdf');
    expect(e.texte()).toContain('Justificatif joint a D-1.');
    await e.cliquer('🏷');
    await e.cocher('input[type=checkbox]');
    expect(e.texte()).toContain('Validation activee');
    expect(e.partis().map((x) => x[0])).toEqual(['POST /depenses/2/validation', 'POST /depenses/2/refus', 'POST /depenses/2/justificatif', jasmine.stringMatching(/^PUT .*reglages$/)] as any);
  });

  it('paie un mois et tient les modeles', async () => {
    const e = await ouvrir();
    await e.cliquer('📅');
    await e.cliquer('Payer');
    await e.saisir('#p-date', '2026-12-06');
    await e.saisir('#p-montant', '80000');
    await e.saisir('#p-ref', 'R-1');
    await e.cocher('input[name=aPayer]');
    await e.valider();
    expect(e.texte()).toContain('Loyer (decembre 2026) : depense D-1 enregistree.');
    await e.cliquer('🔁');
    await e.cliquer('Modifier');
    await e.saisir('#m-jour', '10');
    await e.valider();
    await e.cliquer('+ Nouveau modele');
    await e.page.querySelectorAll<HTMLElement>('input[name=genre]')[1].click();
    await e.stable();
    await e.saisir('#m-libelle', 'Vidange');
    await e.choisir('#m-camion', 'TG-5');
    expect([...e.champ<HTMLSelectElement>('#m-nature').options].map((o) => o.textContent)).toEqual(['Choisir', 'Entretien · Vidange']);
    await e.choisir('#m-nature', 'Entretien');
    await e.saisir('#m-montant', '7000');
    await e.saisir('#m-debut', '2027-01');
    await e.valider();
    await e.cliquer('Supprimer');
    const p = e.partis() as any[];
    expect(p.map((x) => x[0].replace(/ .*(?=\/recurrentes)/, ' '))).toEqual(['POST /recurrentes/4/paiement', 'PUT /recurrentes/4', 'POST /recurrentes', 'DELETE /recurrentes/4']);
    expect(p[0][1]).toEqual({ periode: '2026-12', dateDepense: '2026-12-06', montant: 80000, modePaiement: null, reference: 'R-1', aPayer: true });
    expect(p[1][1]).toEqual({ libelle: 'Loyer', camionId: null, sousCategorie: null, categorieChargeId: 2, fournisseurId: null, montant: 90000, jourEcheance: 10, modePaiement: null, debut: '2026-01', fin: null, actif: true, note: undefined });
    expect(p[2][1]).toEqual(jasmine.objectContaining({ libelle: 'Vidange', camionId: 5, sousCategorie: 'VIDANGE', categorieChargeId: null, montant: 7000, jourEcheance: 5, debut: '2027-01' }));
  });

  it('tient les categories', async () => {
    const e = await ouvrir();
    await e.cliquer('🏷');
    await e.cliquer('+ Nouvelle categorie');
    await e.saisir('#c-nom', ' Eau ');
    await e.valider();
    await e.cliquer('Modifier');
    await e.saisir('#c-icone', 'E');
    await e.valider();
    expect(e.texte()).toContain('Categorie Eau enregistree.');
    await e.cliquer('Supprimer');
    expect((e.partis() as any[]).map((x) => [x[0].replace(/ .*(?=\/categories)/, ' '), x[1]])).toEqual([['POST /categories', { nom: 'Eau', icone: undefined, actif: true }],
      ['PUT /categories/3', { nom: 'Eau', icone: 'E', actif: true }], ['DELETE /categories/3', null]]);
  });

  it('ouvre la saisie depuis la fiche d\'un vehicule, et laisse le lecteur consulter', async () => {
    const e = await ouvrir(['GESTIONNAIRE'], { camionId: '5', nouvelle: 'true' });
    expect(e.page.querySelector('app-formulaire-depense')).not.toBeNull();
    expect(e.lectures.find((x) => /depenses\?/.test(x))).toContain('camionId=5');
    expect(e.lectures.some((x) => /a-valider/.test(x))).toBeFalse();
    expect(e.bouton('🏷')).toBeUndefined();
  });
});
