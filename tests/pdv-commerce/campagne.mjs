// Campagne de test du module Point de vente, variante « Commerce general & distribution ».
//
// Cree une entreprise de test neuve (rien n'est touche dans les autres), son jeu de donnees
// (catalogue, fournisseurs, clients, caisse, personnel), puis deroule les scenarios metier
// par l'API en verifiant chaque resultat. Ecrit un rapport Markdown a cote du script.
//
//   node tests/pdv-commerce/campagne.mjs            (API sur http://127.0.0.1:8085)
//   API=http://127.0.0.1:8086 node tests/pdv-commerce/campagne.mjs
//
// L'API doit tourner avec la confirmation e-mail de l'inscription desactivee (reglage super-admin).
// L'inscription est limitee a 5 par heure et par adresse IP : au-dela, passer par une autre
// adresse locale de la meme API (API=http://[::1]:8085) ou attendre une heure.

import { writeFileSync } from 'node:fs';

const API = (process.env.API ?? 'http://127.0.0.1:8085') + '/api';
const ICI = new URL('.', import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1');
const MARQUE = new Date().toISOString().replace(/[-:T]/g, '').slice(0, 14);
const MDP = 'JeuTest2026!';

// ------------------------------------------------------------------ outils

const resultats = [];
let sectionCourante = '';
const section = (nom) => { sectionCourante = nom; console.log('\n== ' + nom); };
function verifier(nom, ok, detail = '') {
  resultats.push({ section: sectionCourante, nom, ok: !!ok, detail: String(detail ?? '') });
  console.log(`${ok ? '  OK ' : '  KO '} ${nom}${detail !== '' && detail !== undefined ? ' — ' + detail : ''}`);
  return !!ok;
}
const egal = (a, b) => Math.abs(Number(a) - Number(b)) < 0.01;
const f = (n) => Math.round(Number(n)).toLocaleString('fr-FR');

async function appel(methode, chemin, corps, jeton) {
  const r = await fetch(API + chemin, {
    method: methode,
    headers: { 'Content-Type': 'application/json', ...(jeton ? { Authorization: 'Bearer ' + jeton } : {}) },
    body: corps === undefined ? undefined : JSON.stringify(corps)
  });
  const texte = await r.text();
  let donnees = texte;
  try { donnees = texte ? JSON.parse(texte) : null; } catch { /* texte brut (PDF, CSV) */ }
  return { statut: r.status, donnees, message: donnees?.message ?? (typeof donnees === 'string' ? donnees.slice(0, 160) : '') };
}

/** Appel qui doit reussir : leve une erreur lisible sinon. */
async function ok(methode, chemin, corps, jeton) {
  const r = await appel(methode, chemin, corps, jeton);
  if (r.statut >= 400) {
    throw new Error(`${methode} ${chemin} -> ${r.statut} ${r.message}`);
  }
  return r.donnees;
}

/** Une etape : ses erreurs inattendues deviennent un KO, la campagne continue. */
async function etape(nom, fn) {
  try {
    await fn();
  } catch (e) {
    verifier(nom + ' (erreur inattendue)', false, e.message);
  }
}

/** Premiere connexion d'un compte cree par l'administrateur : le mot de passe provisoire est change. */
/** Premiere connexion : le mot de passe provisoire est change, puis le code PIN cree (il deverrouille l'ecran). */
async function connexion(email) {
  const r = await ok('POST', '/auth/login', { email, motDePasse: MDP + '-p' });
  const n = await ok('PUT', '/utilisateurs/moi/mot-de-passe', { motDePasseActuel: MDP + '-p', nouveauMotDePasse: MDP }, r.token);
  await ok('POST', '/auth/pin', { pin: '2468' }, n.token);
  return n.token;
}

const billettage = (montant) => {
  // Decompose un montant en coupures FCFA, pour ouvrir et fermer la caisse.
  const coupures = [10000, 5000, 2000, 1000, 500, 250, 200, 100, 50, 25, 10, 5];
  const lignes = [];
  let reste = Math.round(montant);
  for (const v of coupures) {
    const q = Math.floor(reste / v);
    if (q > 0) { lignes.push({ valeur: v, quantite: q }); reste -= q * v; }
  }
  return lignes;
};

// ------------------------------------------------------------------ contexte partage

const ctx = { art: {}, cat: {}, cli: {}, cond: {} };
const stock = async (cle) => (await ok('GET', `/pdv/articles/${ctx.art[cle].id}`, undefined, ctx.admin)).stockDisponible;
const stockPhysique = async (cle) => (await ok('GET', `/pdv/articles/${ctx.art[cle].id}`, undefined, ctx.admin)).stockActuel;
const client = async (cle) => ok('GET', `/pdv/clients/${ctx.cli[cle].id}`, undefined, ctx.admin);
const session = async () => ok('GET', `/pdv/sessions/${ctx.session.id}`, undefined, ctx.admin);
/** Lignes d'une vente avec leur identifiant (le ticket ne les donne pas). */
const lignesDe = async (numero) => (await ok('GET', `/pdv/retours/vente?numero=${encodeURIComponent(numero)}`, undefined, ctx.gerant)).lignes;
const vendre = (jeton, corps) => appel('POST', '/pdv/ventes', { sessionId: ctx.session.id, ...corps }, jeton);

// ================================================================== 1. Mise en place

section('1. Mise en place de l\'entreprise de test');

await etape('Inscription', async () => {
  const email = `jt-commerce-${MARQUE}@test.local`;
  const r = await appel('POST', '/public/inscription', {
    nomEntreprise: `JT Commerce ${MARQUE}`, pays: 'Togo', telephone: '90000000',
    nom: 'Testeur', prenom: 'Admin', email, motDePasse: MDP,
    modules: ['POINT_DE_VENTE'], variantes: { POINT_DE_VENTE: 'MATERIAUX' }
  });
  ctx.emailAdmin = email;
  verifier('Inscription d\'une entreprise Commerce general', r.statut < 300 && r.donnees?.session?.token,
    r.statut + ' ' + (r.donnees?.message ?? r.message));
  ctx.admin = r.donnees?.session?.token;
  if (!ctx.admin) {
    console.error('Arret : pas de session ouverte (confirmation e-mail active, limite de 5 inscriptions par heure ?)');
    process.exit(2);
  }
  const moi = await ok('GET', '/auth/moi', undefined, ctx.admin);
  ctx.domaine = email.split('@')[1];
  verifier('Variante Commerce general active', JSON.stringify(moi).includes('MATERIAUX'), '');
});

await etape('Personnel', async () => {
  // Le profil Associe n'est propose qu'avec l'option des associes active.
  const pdv = await ok('GET', '/pdv/reglages', undefined, ctx.admin);
  const reg = await appel('PUT', '/pdv/reglages', { ...pdv, associesActif: true }, ctx.admin);
  verifier('Option des associes activee', reg.statut < 300, reg.statut + ' ' + reg.message);
  const comptes = { gerant: ['GERANT', 'Gerant'], caissier: ['CAISSIER', 'Caissier'], associe: ['ASSOCIE', 'Associe'] };
  ctx.users = {};
  for (const [cle, [role, nom]] of Object.entries(comptes)) {
    const email = `jt-${cle}-${MARQUE}@test.local`;
    const u = await ok('POST', '/utilisateurs', { email, nom, prenom: 'JT', telephone: '9100000' + Object.keys(ctx.users).length,
      roles: [role], motDePasse: MDP + '-p' }, ctx.admin);
    ctx.users[cle] = { id: u.id, email };
  }
  ctx.gerant = await connexion(ctx.users.gerant.email);
  ctx.caissier = await connexion(ctx.users.caissier.email);
  ctx.associe = await connexion(ctx.users.associe.email);
  verifier('Gerant, caissier et associe crees et connectes', ctx.gerant && ctx.caissier && ctx.associe);
});

await etape('Reglages', async () => {
  const actuels = await ok('GET', '/pdv/materiaux/reglages', undefined, ctx.admin);
  const voulus = { ...actuels, creditActif: true, creditCaissier: true, plafondDefaut: 200000, delaiPaiementJours: 30,
    acompteMinimum: 20, devisActif: true, devisValiditeJours: 15, factureA4: true, conditionnementsActifs: true,
    livraisonDifferee: true, delaiEchangeJours: 7, clientObligatoire: false };
  const r = await ok('PUT', '/pdv/materiaux/reglages', voulus, ctx.admin);
  ctx.reglagesMateriaux = r;
  verifier('Reglages : credit, devis, facture A4, conditionnements, livraison differee', r.creditActif && r.devisActif
    && r.conditionnementsActifs && r.livraisonDifferee, `acompte min ${r.acompteMinimum} %, plafond ${f(r.plafondDefaut)} F`);
});

await etape('Catalogue', async () => {
  for (const [cle, nom] of [['ciment', 'Ciment & liants'], ['fer', 'Fer & acier'], ['plomberie', 'Plomberie'], ['quinc', 'Quincaillerie']]) {
    ctx.cat[cle] = await ok('POST', '/pdv/categories', { nom, actif: true }, ctx.admin);
  }
  const articles = [
    ['ciment', 'Ciment CPJ 45', 'ciment', 5500, 4800, 'sac', 'JT' + MARQUE + '01'],
    ['fer10', 'Fer de 10', 'fer', 4000, 3300, 'barre', 'JT' + MARQUE + '02'],
    ['tuyau', 'Tuyau PVC 100', 'plomberie', 2500, 1800, 'barre', 'JT' + MARQUE + '03'],
    ['robinet', 'Robinet laiton', 'plomberie', 7500, 5000, 'piece', 'JT' + MARQUE + '04'],
    ['clous', 'Clous de 8', 'quinc', 1200, 900, 'kg', 'JT' + MARQUE + '05']
  ];
  for (const [cle, nom, cat, pv, pa, unite, ean] of articles) {
    ctx.art[cle] = await ok('POST', '/pdv/articles', { nom, categorieId: ctx.cat[cat].id, prixVente: pv, prixAchat: pa, unite,
      suiviStock: true, stockInitial: 0, seuilAlerte: 5, actif: true, codeBarres: ean }, ctx.admin);
  }
  ctx.art.service = await ok('POST', '/pdv/articles', { nom: 'Livraison en ville', categorieId: ctx.cat.quinc.id, prixVente: 2000,
    unite: 'course', suiviStock: false, actif: true }, ctx.admin);
  verifier('4 categories et 6 produits crees', Object.keys(ctx.art).length === 6);

  ctx.cond.tonne = (await ok('PUT', `/pdv/articles/${ctx.art.ciment.id}/conditionnements`,
    [{ nom: 'Tonne (20 sacs)', coefficient: 20, prixVente: 105000, actif: true }], ctx.admin))[0];
  ctx.cond.carton = (await ok('PUT', `/pdv/articles/${ctx.art.clous.id}/conditionnements`,
    [{ nom: 'Carton 25 kg', coefficient: 25, prixVente: 28000, actif: true }], ctx.admin))[0];
  verifier('Conditionnements : tonne de ciment, carton de clous', ctx.cond.tonne?.id && ctx.cond.carton?.id);

  const lu = await appel('GET', `/pdv/articles/code/JT${MARQUE}01`, undefined, ctx.caissier);
  verifier('Lecture du code-barres a la douchette', lu.statut === 200 && lu.donnees.id === ctx.art.ciment.id, lu.donnees?.nom);
});

const commande = (d) => ({ ...d, id: d.resume?.id });

await etape('Fournisseur et approvisionnement', async () => {
  ctx.fournisseur = await ok('POST', '/pdv/fournisseurs', { nom: 'JT Cimenterie du Golfe', telephone: '22200000', ville: 'Lome',
    delaiPaiementJours: 30 }, ctx.admin);
  // Deux receptions a des couts differents : le premier lot entre est le premier vendu (FIFO).
  const c1 = commande(await ok('POST', '/pdv/approvisionnement/commandes', { fournisseurId: ctx.fournisseur.id, fournisseur: ctx.fournisseur.nom, lignes: [
    { articleId: ctx.art.ciment.id, quantite: 100, coutUnitaire: 4700 },
    { articleId: ctx.art.fer10.id, quantite: 200, coutUnitaire: 3300 },
    { articleId: ctx.art.tuyau.id, quantite: 80, coutUnitaire: 1800 },
    { articleId: ctx.art.robinet.id, quantite: 30, coutUnitaire: 5000 },
    { articleId: ctx.art.clous.id, quantite: 100, coutUnitaire: 900 }
  ] }, ctx.admin));
  // Reception partielle : 60 sacs de ciment seulement, puis le reste.
  const lc = c1.lignes.find((l) => l.articleId === ctx.art.ciment.id);
  await ok('POST', `/pdv/approvisionnement/commandes/${c1.id}/reception`, { lignes: c1.lignes.map((l) => ({ ligneId: l.id,
    quantiteRecue: l.articleId === ctx.art.ciment.id ? 60 : l.quantite, coutUnitaire: l.coutUnitaire })) }, ctx.admin);
  verifier('Reception partielle : 60 sacs de ciment en stock', egal(await stock('ciment'), 60), f(await stock('ciment')) + ' sacs');
  await ok('POST', `/pdv/approvisionnement/commandes/${c1.id}/reception`, { lignes: [{ ligneId: lc.id, quantiteRecue: 40,
    coutUnitaire: 4700 }] }, ctx.admin);
  verifier('Reste de la commande recu : 100 sacs', egal(await stock('ciment'), 100), f(await stock('ciment')) + ' sacs');
  const c2 = commande(await ok('POST', '/pdv/approvisionnement/commandes', { fournisseurId: ctx.fournisseur.id, fournisseur: ctx.fournisseur.nom, lignes: [
    { articleId: ctx.art.ciment.id, quantite: 50, coutUnitaire: 5000 }] }, ctx.admin));
  await ok('POST', `/pdv/approvisionnement/commandes/${c2.id}/reception`, null, ctx.admin);
  verifier('Seconde commande a 5 000 F : 150 sacs en stock', egal(await stock('ciment'), 150), f(await stock('ciment')) + ' sacs');
  const lots = await ok('GET', `/pdv/stock/lots?articleId=${ctx.art.ciment.id}`, undefined, ctx.admin);
  const liste = Array.isArray(lots) ? lots : lots.lots ?? lots.content ?? [];
  verifier('Trois lots de ciment : deux receptions a 4 700 F, une a 5 000 F', liste.length === 3, liste.map((l) => `${f(l.quantiteRestante)} x ${f(l.coutUnitaire)}`).join(' / '));
  const dette = await ok('GET', `/pdv/fournisseurs/${ctx.fournisseur.id}/compte`, undefined, ctx.admin);
  // 100 x 4 700 + 200 x 3 300 + 80 x 1 800 + 30 x 5 000 + 100 x 900 + 50 x 5 000
  verifier('Dette fournisseur = valeur recue (1 764 000 F)', egal(dette.fournisseur.du, 1764000), 'du : ' + f(dette.fournisseur.du) + ' F');
});

await etape('Clients', async () => {
  ctx.cli.passage = await ok('POST', '/pdv/clients', { type: 'PARTICULIER', nomFamille: 'KOFFI', prenoms: 'Ama', telephone: '90112233',
    ville: 'Lome' }, ctx.admin);
  ctx.cli.btp = await ok('POST', '/pdv/clients', { type: 'ENTREPRISE', nom: 'JT BTP Construction', telephone: '90223344',
    plafondCredit: 300000, delaiPaiementJours: 30, ville: 'Lome' }, ctx.admin);
  ctx.cli.artisan = await ok('POST', '/pdv/clients', { type: 'ARTISAN', nomFamille: 'MENSAH', prenoms: 'Kodjo', telephone: '90334455',
    plafondCredit: 50000, delaiPaiementJours: 15 }, ctx.admin);
  verifier('3 clients crees (particulier, entreprise, artisan)', ctx.cli.btp?.id && ctx.cli.artisan?.id && ctx.cli.passage?.id);
  const doublon = await ok('GET', '/pdv/clients/par-telephone?telephone=90223344', undefined, ctx.admin);
  verifier('Recherche d\'un client par telephone (doublons)', (Array.isArray(doublon) ? doublon : doublon.content ?? []).length === 1);
});

await etape('Caisse et ouverture de session', async () => {
  ctx.caisse = await ok('POST', '/pdv/caisses', { nom: 'Caisse JT 1', actif: true,
    utilisateurIds: [ctx.users.caissier.id] }, ctx.admin);
  const refus = await appel('POST', '/pdv/sessions', { caisseId: ctx.caisse.id, billettage: billettage(50000) }, ctx.caissier);
  verifier('Le caissier ne peut pas ouvrir la caisse', refus.statut === 403, refus.statut);
  ctx.session = await ok('POST', '/pdv/sessions', { caisseId: ctx.caisse.id, billettage: billettage(50000) }, ctx.gerant);
  verifier('Le gerant ouvre la session avec 50 000 F de fond', egal(ctx.session.fondInitial, 50000), ctx.session.numero);
});

// ================================================================== 2. Ventes

section('2. Ventes au comptoir');

await etape('Vente comptant en especes', async () => {
  const avant = await stock('ciment');
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.ciment.id, quantite: 10 }], modePaiement: 'ESPECES', montantRecu: 60000 });
  ctx.v1 = r.donnees;
  verifier('10 sacs a 5 500 F = 55 000 F', r.statut < 300 && egal(r.donnees.total, 55000), r.statut + ' ' + (r.donnees?.total ?? r.message));
  verifier('Monnaie rendue 5 000 F', egal(r.donnees?.monnaieRendue, 5000), f(r.donnees?.monnaieRendue));
  verifier('Stock du ciment -10', egal(await stock('ciment'), avant - 10), `${f(avant)} -> ${f(await stock('ciment'))}`);
});

await etape('Cout FIFO de la vente', async () => {
  const c = await ok('GET', `/pdv/ventes/${ctx.v1.id}/couts`, undefined, ctx.admin);
  const cout = c.coutTotal ?? c.cout ?? c.lignes?.reduce((s, l) => s + Number(l.cout ?? l.coutTotal ?? 0), 0);
  verifier('Cout pris sur le premier lot : 10 x 4 700 = 47 000 F', egal(cout, 47000), f(cout) + ' F');
});

await etape('Vente au conditionnement (tonne) en mobile money', async () => {
  const avant = await stock('ciment');
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.ciment.id, quantite: 1, conditionnementId: ctx.cond.tonne.id }],
    modePaiement: 'MOBILE_MONEY', referencePaiement: 'TMONEY-JT-1' });
  verifier('1 tonne a 105 000 F', r.statut < 300 && egal(r.donnees.total, 105000), r.statut + ' ' + (r.donnees?.total ?? r.message));
  verifier('La tonne sort 20 sacs du stock', egal(await stock('ciment'), avant - 20), `${f(avant)} -> ${f(await stock('ciment'))}`);
});

await etape('Vente avec remise', async () => {
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 2 }, { articleId: ctx.art.tuyau.id, quantite: 4 }],
    remise: 1000, modePaiement: 'ESPECES', montantRecu: 24000 });
  verifier('2 robinets + 4 tuyaux - 1 000 F de remise = 24 000 F', r.statut < 300 && egal(r.donnees.total, 24000),
    r.statut + ' ' + (r.donnees?.total ?? r.message));
});

await etape('Remise sur un seul produit', async () => {
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 1, remise: 750 },
    { articleId: ctx.art.tuyau.id, quantite: 2 }], modePaiement: 'ESPECES', montantRecu: 11750 });
  verifier('Robinet a 6 750 F (-10 %), tuyaux inchanges a 5 000 F', r.statut < 300 && egal(r.donnees.lignes[0].total, 6750)
    && egal(r.donnees.lignes[1].total, 5000) && egal(r.donnees.total, 11750), r.statut + ' ' + (r.donnees?.total ?? r.message));
  const trop = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 1, remise: 1500 },
    { articleId: ctx.art.tuyau.id, quantite: 10 }], modePaiement: 'ESPECES', montantRecu: 31000 });
  verifier('20 % sur le robinet refuse au caissier, meme si le ticket reste sous 10 %', trop.statut >= 400 && trop.statut < 500
    && /Robinet/.test(trop.message), trop.statut + ' ' + trop.message);
  const d = await ok('POST', '/pdv/devis', { clientNom: 'JT devis remise', lignes: [{ articleId: ctx.art.robinet.id, quantite: 1, remise: 750 },
    { articleId: ctx.art.tuyau.id, quantite: 1 }], remise: 0 }, ctx.caissier);
  const v = await appel('POST', `/pdv/devis/${d.id}/encaissement`, { modePaiement: 'ESPECES', montantRecu: 9250, sessionId: ctx.session.id }, ctx.caissier);
  verifier('Le devis garde la remise du produit a l\'encaissement', v.statut < 300 && egal(v.donnees.lignes[0].remise, 750)
    && egal(v.donnees.total, 9250), v.statut + ' ' + (v.donnees?.total ?? v.message));
  const debut = new Date(Date.now() - 86400000).toISOString();
  const fin = new Date(Date.now() + 86400000).toISOString();
  const rap = await appel('GET', `/pdv/rapports/VENTES?debut=${debut}&fin=${fin}`, undefined, ctx.admin);
  verifier('Rapport des ventes : 2 500 F de remises (ticket 1 000, produits 1 500)', rap.statut === 200
    && egal(rap.donnees.totaux?.remise, 2500), rap.statut + ' ' + JSON.stringify(rap.donnees.totaux ?? rap.message));
});

await etape('Produit sans suivi de stock', async () => {
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.service.id, quantite: 1 }], modePaiement: 'ESPECES', montantRecu: 2000 });
  verifier('Service vendu sans toucher au stock', r.statut < 300 && egal(r.donnees.total, 2000), r.statut + ' ' + r.message);
});

await etape('Refus : stock insuffisant', async () => {
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 500 }], modePaiement: 'ESPECES', montantRecu: 5000000 });
  verifier('Vente au-dela du stock refusee', r.statut >= 400 && r.statut < 500, r.statut + ' ' + r.message);
});

await etape('Refus : especes insuffisantes', async () => {
  const r = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.clous.id, quantite: 5 }], modePaiement: 'ESPECES', montantRecu: 1000 });
  verifier('Montant recu inferieur au total refuse', r.statut >= 400 && r.statut < 500, r.statut + ' ' + r.message);
});

section('3. Credit, reglements et depots clients');

await etape('Vente a credit avec acompte', async () => {
  const r = await vendre(ctx.caissier, { clientId: ctx.cli.btp.id, credit: true, acompte: 40000, modePaiement: 'ESPECES', montantRecu: 40000,
    lignes: [{ articleId: ctx.art.fer10.id, quantite: 50 }] });
  ctx.vCredit = r.donnees;
  verifier('50 barres de fer = 200 000 F, acompte 40 000 F', r.statut < 300 && egal(r.donnees.total, 200000) && egal(r.donnees.resteDu, 160000),
    r.statut + ' ' + (r.donnees ? `reste du ${f(r.donnees.resteDu)}, echeance ${r.donnees.echeance}` : r.message));
  const c = await client('btp');
  verifier('Encours du client = 160 000 F', egal(c.encours, 160000), f(c.encours));
});

await etape('Refus : acompte sous le minimum', async () => {
  const r = await vendre(ctx.caissier, { clientId: ctx.cli.btp.id, credit: true, acompte: 1000, modePaiement: 'ESPECES', montantRecu: 1000,
    lignes: [{ articleId: ctx.art.fer10.id, quantite: 5 }] });
  verifier('Acompte de 5 % refuse (minimum 20 %)', r.statut >= 400 && r.statut < 500, r.statut + ' ' + r.message);
});

await etape('Refus : plafond de credit depasse', async () => {
  // Acompte suffisant (20 %) : seul le plafond peut refuser.
  const r = await vendre(ctx.caissier, { clientId: ctx.cli.btp.id, credit: true, acompte: 40000, modePaiement: 'ESPECES', montantRecu: 40000,
    lignes: [{ articleId: ctx.art.fer10.id, quantite: 50 }] });
  verifier('160 000 dus + 160 000 a credit > plafond 300 000 refuse', r.statut >= 400 && r.statut < 500 && /plafond/i.test(r.message),
    r.statut + ' ' + r.message);
});

await etape('Refus : credit sans fiche client', async () => {
  const r = await vendre(ctx.caissier, { credit: true, acompte: 2000, modePaiement: 'ESPECES', montantRecu: 2000,
    lignes: [{ articleId: ctx.art.clous.id, quantite: 5 }] });
  verifier('Credit sans client refuse', r.statut >= 400 && r.statut < 500, r.statut + ' ' + r.message);
});

await etape('Reglement partiel du client', async () => {
  const r = await appel('POST', `/pdv/clients/${ctx.cli.btp.id}/reglements`, { montant: 60000, modePaiement: 'ESPECES', montantRecu: 60000,
    sessionId: ctx.session.id }, ctx.caissier);
  verifier('Versement de 60 000 F encaisse', r.statut < 300, r.statut + ' ' + (r.donnees?.numero ?? r.message));
  const c = await client('btp');
  verifier('Encours ramene a 100 000 F', egal(c.encours, 100000), f(c.encours));
});

await etape('Refus : versement superieur a la dette', async () => {
  const r = await appel('POST', `/pdv/clients/${ctx.cli.btp.id}/reglements`, { montant: 500000, modePaiement: 'ESPECES', montantRecu: 500000,
    sessionId: ctx.session.id }, ctx.caissier);
  verifier('Versement de 500 000 F pour 100 000 F dus refuse', r.statut >= 400 && r.statut < 500, r.statut + ' ' + r.message);
});

await etape('Depot d\'argent puis achat paye par le compte client', async () => {
  const d = await appel('POST', `/pdv/clients/${ctx.cli.artisan.id}/depots`, { montant: 30000, modePaiement: 'ESPECES', montantRecu: 30000,
    sessionId: ctx.session.id, motif: 'Avance sur chantier' }, ctx.caissier);
  verifier('Depot de 30 000 F par le caissier', d.statut < 300, d.statut + ' ' + (d.donnees?.numero ?? d.message));
  const r = await vendre(ctx.caissier, { clientId: ctx.cli.artisan.id, depot: 12000, modePaiement: 'ESPECES', montantRecu: 0,
    lignes: [{ articleId: ctx.art.clous.id, quantite: 10 }] });
  verifier('Achat de 12 000 F paye entierement par le depot', r.statut < 300 && egal(r.donnees.payeParDepot, 12000),
    r.statut + ' ' + (r.donnees ? 'paye par depot ' + f(r.donnees.payeParDepot) : r.message));
  const solde = await ok('GET', `/pdv/clients/${ctx.cli.artisan.id}/depots`, undefined, ctx.admin);
  verifier('Solde du depot : 18 000 F', egal(solde.solde, 18000), f(solde.solde));
  const trop = await vendre(ctx.caissier, { clientId: ctx.cli.artisan.id, depot: 50000, modePaiement: 'ESPECES', montantRecu: 0,
    lignes: [{ articleId: ctx.art.robinet.id, quantite: 7 }] });
  verifier('Refus : utiliser plus que le solde du depot', trop.statut >= 400 && trop.statut < 500, trop.statut + ' ' + trop.message);
});

section('4. Devis, livraison differee, retour et annulation');

await etape('Devis puis encaissement', async () => {
  const d = await ok('POST', '/pdv/devis', { clientId: ctx.cli.btp.id, lignes: [{ articleId: ctx.art.ciment.id, quantite: 5 },
    { articleId: ctx.art.tuyau.id, quantite: 10 }] }, ctx.caissier);
  verifier('Devis de 52 500 F etabli', egal(d.total, 52500), `${d.numero} : ${f(d.total)} F`);
  const pdf = await fetch(`${API}/pdv/devis/${d.id}/pdf`, { headers: { Authorization: 'Bearer ' + ctx.caissier } });
  verifier('PDF du devis', pdf.status === 200 && (pdf.headers.get('content-type') ?? '').includes('pdf'), pdf.status);
  const e = await appel('POST', `/pdv/devis/${d.id}/encaissement`, { modePaiement: 'ESPECES', montantRecu: 52500, sessionId: ctx.session.id },
    ctx.caissier);
  verifier('Devis encaisse en vente', e.statut < 300 && egal(e.donnees.total, 52500), e.statut + ' ' + (e.donnees?.numero ?? e.message));
  const facture = await fetch(`${API}/pdv/ventes/${e.donnees?.id}/facture-pdf`, { headers: { Authorization: 'Bearer ' + ctx.caissier } });
  verifier('Facture A4 de la vente', facture.status === 200, facture.status);
  const deux = await appel('POST', `/pdv/devis/${d.id}/encaissement`, { modePaiement: 'ESPECES', montantRecu: 52500, sessionId: ctx.session.id },
    ctx.caissier);
  verifier('Refus : encaisser deux fois le meme devis', deux.statut >= 400 && deux.statut < 500, deux.statut + ' ' + deux.message);
});

await etape('Vente avec reste a livrer', async () => {
  const avant = await stockPhysique('fer10');
  const r = await vendre(ctx.caissier, { clientId: ctx.cli.btp.id, modePaiement: 'ESPECES', montantRecu: 80000,
    lignes: [{ articleId: ctx.art.fer10.id, quantite: 20, quantiteLivree: 5 }] });
  ctx.vLivraison = r.donnees;
  verifier('20 barres payees, 5 emportees', r.statut < 300 && egal(r.donnees.total, 80000), r.statut + ' ' + (r.donnees?.numero ?? r.message));
  verifier('Seules les 5 emportees sortent du stock physique', egal(await stockPhysique('fer10'), avant - 5),
    `${f(avant)} -> ${f(await stockPhysique('fer10'))}`);
  const reste = await ok('GET', '/pdv/livraisons/reste', undefined, ctx.admin);
  const liste = Array.isArray(reste) ? reste : reste.content ?? [];
  verifier('La vente apparait dans « reste a livrer »', liste.some((v) => (v.venteId ?? v.id) === ctx.vLivraison.id), liste.length + ' vente(s)');
  const [ligne] = await lignesDe(ctx.vLivraison.numero);
  const b = await appel('POST', `/pdv/ventes/${ctx.vLivraison.id}/livraisons`, { lignes: [{ ligneId: ligne.ligneId, quantite: 15 }],
    recuPar: 'Chef de chantier' }, ctx.caissier);
  verifier('Remise des 15 barres restantes (bon de livraison)', b.statut < 300, b.statut + ' ' + (b.donnees?.numero ?? b.message));
  verifier('Stock physique apres livraison complete', egal(await stockPhysique('fer10'), avant - 20), f(await stockPhysique('fer10')));
});

await etape('Retour d\'un produit', async () => {
  const v = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 3 }], clientId: ctx.cli.passage.id,
    modePaiement: 'ESPECES', montantRecu: 22500 });
  const avant = await stock('robinet');
  const [ligne] = await lignesDe(v.donnees.numero);
  const r = await appel('POST', '/pdv/retours', { venteId: v.donnees.id, clientId: ctx.cli.passage.id, motif: 'Robinet defectueux',
    lignes: [{ ligneId: ligne.ligneId, quantite: 1, etat: 'BON' }] }, ctx.caissier);
  verifier('Le caissier saisit le retour (en attente du gerant)', r.statut < 300, r.statut + ' ' + (r.donnees?.statut ?? r.message));
  const auto = await appel('POST', `/pdv/retours/${r.donnees?.id}/validation`, undefined, ctx.caissier);
  verifier('Le caissier ne peut pas valider son retour', auto.statut === 403, auto.statut);
  const val = await appel('POST', `/pdv/retours/${r.donnees?.id}/validation`, undefined, ctx.gerant);
  verifier('Le gerant valide le retour', val.statut < 300, val.statut + ' ' + (val.donnees?.statut ?? val.message));
  verifier('Le robinet revient en stock', egal(await stock('robinet'), avant + 1), `${f(avant)} -> ${f(await stock('robinet'))}`);
  const depots = await ok('GET', `/pdv/clients/${ctx.cli.passage.id}/depots`, undefined, ctx.admin);
  verifier('Avoir de 7 500 F sur le compte du client', egal(depots.solde, 7500), f(depots.solde));
});

await etape('Retour d\'un produit pas encore livre', async () => {
  const v = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.robinet.id, quantite: 5, quantiteLivree: 2 }],
    clientId: ctx.cli.passage.id, modePaiement: 'ESPECES', montantRecu: 37500 });
  const lignes = await lignesDe(v.donnees.numero);
  const reste = lignes.find((l) => l.nonLivre);
  verifier('Part livree (2) et part a livrer (3) proposees au retour', lignes.length === 2 && egal(reste?.retournable, 3),
    JSON.stringify(lignes.map((l) => [l.nonLivre, l.retournable])));
  const [dispo, physique] = [await stock('robinet'), await stockPhysique('robinet')];
  const demande = (quantite) => ({ venteId: v.donnees.id, motif: 'Le client change d\'avis',
    lignes: [{ ligneId: reste.ligneId, quantite, nonLivre: true }] });
  const trop = await appel('POST', '/pdv/retours', demande(4), ctx.caissier);
  verifier('Rendre plus que le reste a livrer : refuse', trop.statut >= 400, trop.message);
  const r = await appel('POST', '/pdv/retours', demande(2), ctx.caissier);
  const val = await appel('POST', `/pdv/retours/${r.donnees?.id}/validation`, undefined, ctx.gerant);
  verifier('Retour valide sans livraison prealable : avoir de 15 000 F', val.statut < 300 && egal(val.donnees?.montantAvoir, 15000),
    val.statut + ' ' + (val.donnees?.montantAvoir ?? val.message));
  verifier('2 de nouveau a vendre, stock physique inchange', egal(await stock('robinet'), dispo + 2)
    && egal(await stockPhysique('robinet'), physique), `${dispo} -> ${await stock('robinet')} / ${physique}`);
  const apres = await lignesDe(v.donnees.numero);
  verifier('Il reste 1 a livrer et 2 livres', egal(apres.find((l) => l.nonLivre)?.livree, 1) && egal(apres.find((l) => !l.nonLivre)?.livree, 2));
  const bons = await ok('GET', `/pdv/ventes/${v.donnees.id}/livraisons`, undefined, ctx.gerant);
  const annule = await appel('POST', `/pdv/livraisons/${bons[0]?.id}/annulation`, { motif: 'Erreur' }, ctx.gerant);
  verifier('Le bon de livraison reste annulable apres un retour du non livre', annule.statut < 300, annule.statut + ' ' + (annule.message ?? ''));
});

await etape('Annulation d\'une vente', async () => {
  const v = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.tuyau.id, quantite: 6 }], modePaiement: 'ESPECES', montantRecu: 15000 });
  const avant = await stock('tuyau');
  const refus = await appel('POST', `/pdv/ventes/${v.donnees.id}/annulation`, { motif: 'Erreur de saisie' }, ctx.caissier);
  verifier('Le caissier ne peut pas annuler une vente', refus.statut === 403, refus.statut);
  const r = await appel('POST', `/pdv/ventes/${v.donnees.id}/annulation`, { motif: 'Erreur de saisie' }, ctx.gerant);
  verifier('Le gerant annule la vente', r.statut < 300 && r.donnees?.statut === 'ANNULEE', r.statut + ' ' + (r.donnees?.statut ?? r.message));
  verifier('Les 6 tuyaux reviennent en stock', egal(await stock('tuyau'), avant + 6), `${f(avant)} -> ${f(await stock('tuyau'))}`);
});

section('5. Stock');

await etape('Perte et inventaire', async () => {
  const avant = await stock('clous');
  const p = await appel('POST', '/pdv/stock/mouvements', { articleId: ctx.art.clous.id, type: 'PERTE', quantite: 2, motif: 'Sac perce' }, ctx.gerant);
  verifier('Perte de 2 kg de clous', p.statut < 300 && egal(await stock('clous'), avant - 2), p.statut + ' ' + f(await stock('clous')));
  const inv = await appel('POST', '/pdv/stock/inventaire', { comptages: [{ articleId: ctx.art.clous.id, quantite: 80 }], motif: 'Inventaire JT' },
    ctx.gerant);
  verifier('Inventaire : stock ramene a 80 kg', inv.statut < 300 && egal(await stock('clous'), 80), inv.statut + ' ' + (inv.message || f(await stock('clous'))));
});

// ================================================================== 6. Caisse

section('6. Depense, controle et fermeture de la caisse');

await etape('Depense payee par la caisse', async () => {
  const cats = await ok('GET', '/pdv/depenses/categories', undefined, ctx.gerant);
  const cat = (Array.isArray(cats) ? cats : cats.content)[0];
  const r = await appel('POST', '/pdv/depenses', { categorieId: cat.id, libelle: 'Carburant livraison JT', montant: 5000,
    dateDepense: new Date().toISOString().slice(0, 10), mode: 'CAISSE', sessionId: ctx.session.id }, ctx.gerant);
  verifier('Depense de 5 000 F sortie de la caisse', r.statut < 300, r.statut + ' ' + (r.donnees?.statut ?? r.message));
});

await etape('Ventes de la session (filtres et totaux)', async () => {
  const t = await ok('GET', `/pdv/ventes/totaux?sessionId=${ctx.session.id}`, undefined, ctx.gerant);
  const tm = await ok('GET', `/pdv/ventes/totaux?sessionId=${ctx.session.id}&mode=MOBILE_MONEY`, undefined, ctx.gerant);
  verifier('Total filtre par mobile money = 105 000 F', egal(tm.total, 105000), `${tm.nombre} vente(s), ${f(tm.total)} F`);
  const s = await session();
  verifier('Total des ventes = chiffre d\'affaires de la session', egal(t.total, s.chiffreAffaires), `${f(t.total)} / ${f(s.chiffreAffaires)}`);
  const parProduit = await appel('GET', `/pdv/sessions/${ctx.session.id}/produits`, undefined, ctx.gerant);
  verifier('Ventes de la session par produit', parProduit.statut === 200, parProduit.statut);
});

await etape('Fermeture', async () => {
  const s = await session();
  ctx.attendues = s.especesAttendues;
  const refus = await appel('POST', `/pdv/sessions/${ctx.session.id}/cloture`, { billettage: billettage(s.especesAttendues) }, ctx.caissier);
  verifier('Le caissier ne peut pas fermer la caisse', refus.statut === 403, refus.statut);
  const sansJustif = await appel('POST', `/pdv/sessions/${ctx.session.id}/cloture`, { billettage: billettage(s.especesAttendues - 1000) }, ctx.gerant);
  verifier('Refus : ecart de 1 000 F sans justification', sansJustif.statut >= 400 && sansJustif.statut < 500, sansJustif.statut + ' ' + sansJustif.message);
  const r = await appel('POST', `/pdv/sessions/${ctx.session.id}/cloture`, { billettage: billettage(s.especesAttendues),
    observations: 'Fermeture de la campagne de test' }, ctx.gerant);
  verifier('Fermeture avec la caisse juste', r.statut < 300 && egal(r.donnees.ecart, 0),
    r.statut + ' ' + (r.donnees ? `attendu ${f(r.donnees.montantTheorique)}, compte ${f(r.donnees.montantCompte)}, ecart ${f(r.donnees.ecart)}` : r.message));
  const pdf = await fetch(`${API}/pdv/sessions/${ctx.session.id}/rapport-pdf`, { headers: { Authorization: 'Bearer ' + ctx.gerant } });
  verifier('Rapport de caisse en PDF', pdf.status === 200, pdf.status);
  const apres = await vendre(ctx.caissier, { lignes: [{ articleId: ctx.art.clous.id, quantite: 1 }], modePaiement: 'ESPECES', montantRecu: 1200 });
  verifier('Refus : vendre sur une session fermee', apres.statut >= 400 && apres.statut < 500, apres.statut + ' ' + apres.message);
});

// ================================================================== 7. Rapports

section('7. Rapports et tableau de bord');

await etape('Rapports', async () => {
  const rapports = await ok('GET', '/pdv/rapports', undefined, ctx.admin);
  const types = (Array.isArray(rapports) ? rapports : rapports.types ?? rapports.rapports ?? []).map((r) => r.type ?? r.code ?? r);
  const jour = new Date().toISOString().slice(0, 10);
  const echecs = [];
  for (const t of types) {
    const r = await appel('GET', `/pdv/rapports/${t}?debut=${jour}&fin=${jour}&du=${jour}&au=${jour}`, undefined, ctx.admin);
    if (r.statut >= 500) echecs.push(`${t} (${r.statut})`);
  }
  verifier(`${types.length} rapports calcules sans erreur serveur`, types.length > 0 && echecs.length === 0, echecs.join(', '));
  const tb = await appel('GET', '/pdv/tableau-bord', undefined, ctx.admin);
  verifier('Tableau de bord', tb.statut === 200, tb.statut);
});

// ================================================================== 8. Produits des associes

section('8. Produits finances par un associe');

await etape('Compte de produits finances', async () => {
  const formulaire = await ok('GET', '/pdv/comptes-speciaux/formulaire', undefined, ctx.admin);
  const associe = formulaire.associes.find((a) => a.id === ctx.users.associe.id);
  verifier('L\'associe est propose', !!associe, formulaire.associes.map((a) => a.libelle).join(', '));
  const stockPlomberie = await ok('GET', `/pdv/comptes-speciaux/apercu?categorieIds=${ctx.cat.plomberie.id}`, undefined, ctx.admin);
  const r = await appel('POST', '/pdv/comptes-speciaux/assistant', { nom: 'Plomberie JT', articleIds: [], categorieIds: [ctx.cat.plomberie.id],
    financeurs: [{ associeId: ctx.users.associe.id, tauxFinancement: 60, tauxMarge: 60 }], marges: true,
    apportsStock: [{ associeId: ctx.users.associe.id, montant: Math.round(Number(stockPlomberie.valeurStock ?? 0) * 0.6) }] }, ctx.admin);
  ctx.compte = r.donnees?.compte;
  verifier('Compte « Plomberie JT » cree, associe a 60 %', r.statut < 300 && ctx.compte?.id, r.statut + ' ' + (r.message || ctx.compte?.nom));

  // Nouvelle session : une vente de plomberie et une de ciment.
  ctx.session = await ok('POST', '/pdv/sessions', { caisseId: ctx.caisse.id, billettage: billettage(20000) }, ctx.gerant);
  await ok('POST', '/pdv/ventes', { sessionId: ctx.session.id, lignes: [{ articleId: ctx.art.robinet.id, quantite: 2 }], modePaiement: 'ESPECES', montantRecu: 15000 }, ctx.caissier);
  await ok('POST', '/pdv/ventes', { sessionId: ctx.session.id, lignes: [{ articleId: ctx.art.ciment.id, quantite: 2 }], modePaiement: 'ESPECES', montantRecu: 11000 }, ctx.caissier);
  const g = await ok('GET', `/pdv/sessions/${ctx.session.id}/ventes-financees`, undefined, ctx.gerant);
  verifier('Fermeture : 15 000 F de plomberie et 11 000 F d\'autres produits', g.comptes.length === 1 && egal(g.comptes[0].montant, 15000)
    && egal(g.autres, 11000), JSON.stringify(g.comptes.map((c) => [c.nom, c.montant])) + ' autres ' + f(g.autres));
  verifier('Le gerant voit l\'associe et son taux', g.comptes[0]?.financeurs?.length === 1, JSON.stringify(g.comptes[0]?.financeurs ?? []));
  const c = await ok('GET', `/pdv/sessions/${ctx.session.id}/ventes-financees`, undefined, ctx.caissier);
  verifier('Le caissier voit le montant sans l\'associe ni son taux', egal(c.comptes[0]?.montant, 15000) && c.comptes[0]?.financeurs?.length === 0,
    JSON.stringify(c.comptes[0]?.financeurs));
  const debutMois = new Date(new Date().getFullYear(), new Date().getMonth(), 1).toISOString();
  const mien = await appel('GET', `/pdv/mes-produits-finances?debut=${debutMois}&fin=${new Date(Date.now() + 60000).toISOString()}`,
    undefined, ctx.associe);
  verifier('L\'associe voit son compte', mien.statut === 200 && JSON.stringify(mien.donnees).includes('Plomberie JT'), mien.statut);
  const s = await session();
  await ok('POST', `/pdv/sessions/${ctx.session.id}/cloture`, { billettage: billettage(s.especesAttendues) }, ctx.gerant);
});

// ================================================================== 9. Droits

section('9. Droits du caissier');

await etape('Ce que le caissier ne peut pas faire', async () => {
  const essais = [
    ['Creer un produit', 'POST', '/pdv/articles', { nom: 'Interdit', prixVente: 1, suiviStock: false }],
    ['Modifier les reglages', 'PUT', '/pdv/materiaux/reglages', ctx.reglagesMateriaux],
    ['Voir les comptes de produits finances', 'GET', '/pdv/comptes-speciaux'],
    ['Saisir une perte de stock', 'POST', '/pdv/stock/mouvements', { articleId: ctx.art.clous.id, type: 'PERTE', quantite: 1, motif: 'x' }],
    ['Creer une caisse', 'POST', '/pdv/caisses', { nom: 'Interdite', utilisateurIds: [] }]
  ];
  for (const [nom, m, p, corps] of essais) {
    const r = await appel(m, p, corps, ctx.caissier);
    verifier(nom + ' : refuse', r.statut === 403, r.statut);
  }
});

section('10. Total saisi a la commande, remises des devis');

await etape('Commande fournisseur au total', async () => {
  const c = commande(await ok('POST', '/pdv/approvisionnement/commandes', { fournisseurId: ctx.fournisseur.id, fournisseur: ctx.fournisseur.nom,
    lignes: [{ articleId: ctx.art.clous.id, quantite: 30000, total: 100000 }] }, ctx.admin));
  const relue = await ok('GET', `/pdv/approvisionnement/commandes/${c.id}`, undefined, ctx.admin);
  verifier('30 000 pour 100 000 F : total exact une fois relu', Number(relue.resume.total) === 100000
    && egal(relue.lignes[0].totalSaisi, 100000), relue.resume.total + ' / ' + relue.lignes[0].coutUnitaire);
  let r;
  for (const quantiteRecue of [7000, 23000]) {
    r = await ok('POST', `/pdv/approvisionnement/commandes/${c.id}/reception`, { lignes: [{ ligneId: relue.lignes[0].id, quantiteRecue,
      coutUnitaire: relue.lignes[0].coutUnitaire }] }, ctx.admin);
  }
  verifier('Recu en deux fois : dette de 100 000 F juste', Number(r.resume.montantRecu) === 100000, r.resume.montantRecu);
});

await etape('Devis avec une remise au-dela du plafond du caissier', async () => {
  ctx.session = await ok('POST', '/pdv/sessions', { caisseId: ctx.caisse.id, billettage: billettage(20000) }, ctx.gerant);
  const corps = { clientNom: 'JT devis gerant', lignes: [{ articleId: ctx.art.tuyau.id, quantite: 1, remise: 1000 }], remise: 0 };
  const payer = (id) => appel('POST', `/pdv/devis/${id}/encaissement`, { modePaiement: 'ESPECES', montantRecu: 5000, sessionId: ctx.session.id }, ctx.caissier);
  const duCaissier = await payer((await ok('POST', '/pdv/devis', corps, ctx.caissier)).id);
  verifier('Devis du caissier : refuse', duCaissier.statut >= 400 && /au plus/.test(duCaissier.message), duCaissier.message);
  const repris = await ok('POST', '/pdv/devis', corps, ctx.gerant);
  await ok('PUT', `/pdv/devis/${repris.id}`, corps, ctx.caissier);
  const modifie = await payer(repris.id);
  verifier('Devis du gerant modifie par le caissier : refuse', modifie.statut >= 400 && /au plus/.test(modifie.message), modifie.message);
  const duGerant = await payer((await ok('POST', '/pdv/devis', corps, ctx.gerant)).id);
  verifier('Devis du gerant : le caissier l\'encaisse', duGerant.statut < 300, duGerant.statut + ' ' + (duGerant.message ?? ''));
});

await etape('Vente au poids : montants au franc', async () => {
  const pv = Number(ctx.art.clous.prixVente);
  const attendu = Math.round(pv * 0.333);
  const achat = (quantite) => ({ lignes: [{ articleId: ctx.art.clous.id, quantite }], modePaiement: 'ESPECES', montantRecu: 50000 });
  const v = await vendre(ctx.caissier, achat(0.333));
  verifier(`0,333 kg a ${pv} F : ${attendu} F`, Number(v.donnees?.total) === attendu, v.donnees?.total + ' ' + (v.message ?? ''));
  const refus = await vendre(ctx.caissier, achat(0.3333));
  verifier('Quatre decimales : refuse', refus.statut >= 400 && /3 au plus/.test(refus.message), refus.message);
  const [ligne] = await lignesDe(v.donnees.numero);
  const r = await appel('POST', '/pdv/retours', { venteId: v.donnees.id, clientId: ctx.cli.passage.id, motif: 'Trop pris',
    lignes: [{ ligneId: ligne.ligneId, quantite: 0.1 }] }, ctx.caissier);
  verifier('Retour de 0,1 kg : avoir au franc', Number(r.donnees?.montant) === Math.round(pv * 0.1), r.donnees?.montant + ' ' + (r.message ?? ''));
});

// En dernier : creer un entrepot change le circuit de livraison de l'entreprise.
await etape('Bon de retrait : reponse perdue, puis envoi hors ligne de la meme remise', async () => {
  const entrepot = await ok('POST', '/pdv/lieux', { nom: 'Entrepot JT', type: 'ENTREPOT' }, ctx.admin);
  const principal = (await ok('GET', '/pdv/lieux', undefined, ctx.admin)).find((l) => l.id !== entrepot.id);
  const v = await vendre(ctx.caissier, { modePaiement: 'ESPECES', montantRecu: 100000,
    lignes: [{ articleId: ctx.art.fer10.id, quantite: 4, quantiteLivree: 0, lieuId: principal.id }] });
  const [bon] = await ok('GET', `/pdv/ventes/${v.donnees?.id}/retraits`, undefined, ctx.admin);
  const remise = { lignes: [{ ligneId: bon.lignes[0].ligneId, quantite: 1 }], cle: `jt-${MARQUE}` };
  const enLigne = await appel('POST', `/pdv/retraits/${bon.id}/remise`, remise, ctx.admin);
  const [renvoi] = await ok('POST', '/pdv/retraits/synchronisation', [{ ...remise, bonId: bon.id, faiteLe: new Date().toISOString() }], ctx.admin);
  verifier('Le serveur reconnait la remise deja faite', enLigne.statut < 300 && renvoi.statut === 'ENREGISTREE'
    && renvoi.bonLivraisonId === enLigne.donnees.id, enLigne.statut + ' ' + (enLigne.message ?? '') + ' ' + renvoi.message);
  const [apres] = await ok('GET', `/pdv/ventes/${v.donnees.id}/retraits`, undefined, ctx.admin);
  verifier('Une seule barre servie, pas deux', egal(apres.lignes[0].servi, 1), f(apres.lignes[0].servi));
});

// ================================================================== rapport

const total = resultats.length;
const ko = resultats.filter((r) => !r.ok);
const lignes = [
  `# Campagne de test — PDV Commerce general`,
  '',
  `- Date : ${new Date().toLocaleString('fr-FR')}`,
  `- API : ${API}`,
  `- Entreprise de test : JT Commerce ${MARQUE} (administrateur ${ctx.emailAdmin ?? '?'}, mot de passe ${MDP})`,
  `- Resultat : **${total - ko.length} / ${total} verifications reussies**${ko.length ? `, ${ko.length} en echec` : ''}`,
  ''
];
let s = '';
for (const r of resultats) {
  if (r.section !== s) { s = r.section; lignes.push('', `## ${s}`, '', '| | Verification | Detail |', '|---|---|---|'); }
  lignes.push(`| ${r.ok ? '✅' : '❌'} | ${r.nom} | ${r.detail.replace(/\|/g, '/').slice(0, 220)} |`);
}
const fichier = `${ICI}rapport-${MARQUE}.md`;
writeFileSync(fichier, lignes.join('\n') + '\n');
console.log(`\n${total - ko.length} / ${total} reussies. Rapport : ${fichier}`);
process.exit(ko.length ? 1 : 0);
