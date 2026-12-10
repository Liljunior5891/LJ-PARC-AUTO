// Jeu d'essai « Commerce general & distribution » : associe financeur, partage du benefice,
// lots FIFO apres changement de prix, fonds de reserve.
//
// Cree une entreprise neuve et la laisse en place pour la consulter a l'ecran. Chaque etape
// verifie les chiffres attendus (calcules a la main dans les commentaires) et le compte rendu
// est ecrit a cote du script (jeu-associes-<date>.md, non commite : il contient le mot de passe).
//
//   node tests/pdv-commerce/jeu-associes.mjs          (API sur http://127.0.0.1:8085)
//
// Scenario :
//   1. Entreprise Commerce general, options associes et fonds de reserve actives.
//   2. Associe qui finance 100 % de la categorie Ferraillage et touche 50 % de sa marge.
//   3. Apport de l'associe (1 000 000 F) qui paie la 1re commande de ferraillage.
//   4. Ventes de ferraillage et d'autres produits : partage du benefice.
//   5. Second arrivage plus cher et nouveau prix de vente : lots FIFO.
//   6. Fonds de reserve alimente par l'entreprise et l'associe, puis depenses payees par le fonds.

import { randomUUID } from 'node:crypto';
import { writeFileSync } from 'node:fs';

const API = (process.env.API ?? 'http://127.0.0.1:8085') + '/api';
const ICI = new URL('.', import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1');
const MARQUE = new Date().toISOString().replace(/[-:T]/g, '').slice(0, 14);
// Tire a chaque essai ; le rapport (non commite) le donne pour se connecter.
const MDP = 'Jeu-' + randomUUID().slice(0, 13) + '!A9';
const AUJOURDHUI = new Date().toISOString().slice(0, 10);

// ------------------------------------------------------------------ outils

const resultats = [];
const notes = [];
let sectionCourante = '';
const section = (nom) => { sectionCourante = nom; console.log('\n== ' + nom); };
function verifier(nom, ok, detail = '') {
  resultats.push({ section: sectionCourante, nom, ok: !!ok, detail: String(detail ?? '') });
  console.log(`${ok ? '  OK ' : '  KO '} ${nom}${detail !== '' ? ' — ' + detail : ''}`);
  return !!ok;
}
const noter = (texte) => { notes.push({ section: sectionCourante, texte }); console.log('     ' + texte); };
const egal = (a, b) => Math.abs(Number(a) - Number(b)) < 0.5;
const f = (n) => Math.round(Number(n)).toLocaleString('fr-FR').replace(/ | /g, ' ');

async function appel(methode, chemin, corps, jeton) {
  const multipart = corps instanceof FormData;
  const r = await fetch(API + chemin, {
    method: methode,
    headers: { ...(multipart || corps === undefined ? {} : { 'Content-Type': 'application/json' }),
      ...(jeton ? { Authorization: 'Bearer ' + jeton } : {}) },
    body: corps === undefined ? undefined : multipart ? corps : JSON.stringify(corps)
  });
  const texte = await r.text();
  let donnees = texte;
  try { donnees = texte ? JSON.parse(texte) : null; } catch { /* texte brut */ }
  return { statut: r.status, donnees, message: donnees?.message ?? (typeof donnees === 'string' ? donnees.slice(0, 160) : '') };
}

async function ok(methode, chemin, corps, jeton) {
  const r = await appel(methode, chemin, corps, jeton);
  if (r.statut >= 400) {
    throw new Error(`${methode} ${chemin} -> ${r.statut} ${r.message}`);
  }
  return r.donnees;
}

async function etape(nom, fn) {
  try {
    await fn();
  } catch (e) {
    verifier(nom + ' (erreur inattendue)', false, e.message);
  }
}

async function connexion(email) {
  const r = await ok('POST', '/auth/login', { email, motDePasse: MDP + '-p' });
  const n = await ok('PUT', '/utilisateurs/moi/mot-de-passe', { motDePasseActuel: MDP + '-p', nouveauMotDePasse: MDP }, r.token);
  await ok('POST', '/auth/pin', { pin: '2468' }, n.token);
  return n.token;
}

const billettage = (montant) => {
  const coupures = [10000, 5000, 2000, 1000, 500, 250, 200, 100, 50, 25, 10, 5];
  const lignes = [];
  let reste = Math.round(montant);
  for (const v of coupures) {
    const q = Math.floor(reste / v);
    if (q > 0) { lignes.push({ valeur: v, quantite: q }); reste -= q * v; }
  }
  return lignes;
};

const ctx = { art: {}, cat: {} };
const debutMois = new Date(new Date().getFullYear(), new Date().getMonth(), 1).toISOString();
const finJour = new Date(Date.now() + 60_000).toISOString();
const compteSpecial = async () => (await ok('GET', `/pdv/comptes-speciaux/${ctx.compte.id}`, undefined, ctx.admin));
const benefices = async (jeton = ctx.admin) =>
  ok('GET', `/pdv/associes/benefices?debut=${encodeURIComponent(debutMois)}&fin=${encodeURIComponent(finJour)}`, undefined, jeton);
const lots = async (cle) => {
  const l = await ok('GET', `/pdv/stock/lots?articleId=${ctx.art[cle].id}`, undefined, ctx.admin);
  return Array.isArray(l) ? l : l.lots ?? l.content ?? [];
};
const vendre = async (lignes, recu) => {
  const total = lignes.reduce((s, [cle, q]) => s + q * ctx.prix[cle], 0);
  const v = await ok('POST', '/pdv/ventes', { sessionId: ctx.session.id, modePaiement: 'ESPECES', montantRecu: recu ?? total,
    lignes: lignes.map(([cle, quantite]) => ({ articleId: ctx.art[cle].id, quantite })) }, ctx.caissier);
  return v;
};
const commande = async (lignes) => {
  const c = await ok('POST', '/pdv/approvisionnement/commandes', { fournisseurId: ctx.fournisseur.id, fournisseur: ctx.fournisseur.nom,
    lignes: lignes.map(([cle, quantite, coutUnitaire]) => ({ articleId: ctx.art[cle].id, quantite, coutUnitaire })) }, ctx.admin);
  const id = c.resume?.id ?? c.id;
  await ok('POST', `/pdv/approvisionnement/commandes/${id}/reception`, null, ctx.admin);
  return c;
};

// ================================================================== 1

section('1. Entreprise Commerce general avec les options associes et fonds de reserve');

await etape('Inscription', async () => {
  const email = `jeu-associes-${MARQUE}@test.local`;
  const r = await appel('POST', '/public/inscription', {
    nomEntreprise: `JE Distribution ${MARQUE.slice(8, 12)}`, pays: 'Togo', telephone: '90000000',
    nom: 'Essai', prenom: 'Admin', email, motDePasse: MDP,
    modules: ['POINT_DE_VENTE'], variantes: { POINT_DE_VENTE: 'MATERIAUX' }
  });
  ctx.emailAdmin = email;
  ctx.entreprise = `JE Distribution ${MARQUE.slice(8, 12)}`;
  ctx.admin = r.donnees?.session?.token;
  verifier('Entreprise creee, module Point de vente « Commerce general »', r.statut < 300 && ctx.admin, `${r.statut} ${ctx.entreprise}`);
  if (!ctx.admin) {
    console.error('Arret : pas de session (confirmation e-mail active, ou plus de 5 inscriptions dans l\'heure ?)');
    process.exit(2);
  }
  const pdv = await ok('GET', '/pdv/reglages', undefined, ctx.admin);
  const reg = await ok('PUT', '/pdv/reglages', { ...pdv, associesActif: true, fondsReserveActif: true, versementAssociesAnticipe: true }, ctx.admin);
  verifier('Options activees : associes, fonds de reserve, versement des parts a tout moment',
    reg.associesActif && reg.fondsReserveActif && reg.versementAssociesAnticipe);
});

await etape('Personnel', async () => {
  ctx.users = {};
  for (const [cle, role, nom, prenom] of [['gerant', 'GERANT', 'AMEGAN', 'Yao'], ['caissier', 'CAISSIER', 'DOSSOU', 'Afi'],
    ['associe', 'ASSOCIE', 'AGBEKO', 'Kossi']]) {
    const email = `je-${cle}-${MARQUE}@test.local`;
    const u = await ok('POST', '/utilisateurs', { email, nom, prenom, telephone: '9200000' + Object.keys(ctx.users).length,
      roles: [role], motDePasse: MDP + '-p' }, ctx.admin);
    ctx.users[cle] = { id: u.id, email, nom: `${prenom} ${nom}` };
  }
  ctx.gerant = await connexion(ctx.users.gerant.email);
  ctx.caissier = await connexion(ctx.users.caissier.email);
  ctx.associe = await connexion(ctx.users.associe.email);
  verifier('Gerant, caissier et associe (Kossi AGBEKO) crees', ctx.gerant && ctx.caissier && ctx.associe);
});

await etape('Catalogue', async () => {
  for (const [cle, nom] of [['fer', 'Ferraillage'], ['ciment', 'Ciment & liants'], ['quinc', 'Quincaillerie']]) {
    ctx.cat[cle] = await ok('POST', '/pdv/categories', { nom, actif: true }, ctx.admin);
  }
  ctx.prix = { fer8: 3000, fer10: 4000, fer12: 5500, ciment: 5500, clous: 1200 };
  const articles = [
    ['fer8', 'Fer de 8', 'fer', 2500, 'barre'],
    ['fer10', 'Fer de 10', 'fer', 3300, 'barre'],
    ['fer12', 'Fer de 12', 'fer', 4800, 'barre'],
    ['ciment', 'Ciment CPJ 45', 'ciment', 4700, 'sac'],
    ['clous', 'Clous de 8', 'quinc', 900, 'kg']
  ];
  for (const [cle, nom, cat, pa, unite] of articles) {
    ctx.art[cle] = await ok('POST', '/pdv/articles', { nom, categorieId: ctx.cat[cat].id, prixVente: ctx.prix[cle], prixAchat: pa,
      unite, suiviStock: true, stockInitial: 0, seuilAlerte: 5, actif: true }, ctx.admin);
  }
  ctx.fournisseur = await ok('POST', '/pdv/fournisseurs', { nom: 'Aciers et Ciments du Golfe', telephone: '22210000', ville: 'Lome',
    delaiPaiementJours: 30 }, ctx.admin);
  verifier('3 categories (Ferraillage, Ciment, Quincaillerie), 5 produits, 1 fournisseur', Object.keys(ctx.art).length === 5);
});

// ================================================================== 2

section('2. Associe : 100 % du financement du ferraillage, 50 % de sa marge');

await etape('Compte des produits finances', async () => {
  const d = await ok('POST', '/pdv/comptes-speciaux/assistant', {
    nom: 'Ferraillage - Kossi AGBEKO', articleIds: [], categorieIds: [ctx.cat.fer.id],
    financeurs: [{ associeId: ctx.users.associe.id, tauxFinancement: 100, tauxMarge: 50 }], marges: true, apportsStock: []
  }, ctx.admin);
  ctx.compte = d.compte;
  const fin = d.compte.financeurs.find((x) => x.associeId === ctx.users.associe.id);
  verifier('Compte « Ferraillage » : Kossi AGBEKO finance 100 %', fin && egal(fin.tauxFinancement, 100),
    `${d.compte.nom}, ${d.compte.categories} categorie, ${d.compte.produits} produit(s)`);
  const associes = await ok('GET', '/pdv/associes', undefined, ctx.admin);
  const a = associes.find((x) => x.id === ctx.users.associe.id || x.associeId === ctx.users.associe.id);
  const parts = JSON.stringify(a ?? {});
  verifier('Part de marge de l\'associe sur le Ferraillage : 50 % (le reste a l\'entreprise)', /50/.test(parts), parts.slice(0, 200));
});

// ================================================================== 3

section('3. Apport de l\'associe et 1re commande de ferraillage');

await etape('Apport de fonds', async () => {
  const a = await ok('POST', '/pdv/apports', { associeId: ctx.users.associe.id, montant: 1000000, dateApport: AUJOURDHUI,
    modeVersement: 'VIREMENT', reference: 'VIR-AGBEKO-001', destination: 'BANQUE', compteSpecialId: ctx.compte.id,
    observations: 'Financement de la 1re commande de ferraillage' }, ctx.admin);
  verifier('Apport de 1 000 000 F par virement, destine au compte Ferraillage', egal(a.montant, 1000000), a.numero);
  const c = await compteSpecial();
  verifier('Solde du compte Ferraillage = 1 000 000 F', egal(c.compte.situation.solde, 1000000), f(c.compte.situation.solde) + ' F');
});

await etape('Commande mixte : ferraillage et autres produits', async () => {
  // Ferraillage : 100 x 2 500 + 100 x 3 300 + 50 x 4 800 = 820 000 F, impute au compte de l'associe.
  // Ciment 100 x 4 700 + clous 50 x 900 = 515 000 F, a la charge de l'entreprise.
  await commande([['fer8', 100, 2500], ['fer10', 100, 3300], ['fer12', 50, 4800], ['ciment', 100, 4700], ['clous', 50, 900]]);
  const c = await compteSpecial();
  const s = c.compte.situation;
  verifier('Achats imputes au compte : 820 000 F (lignes de ferraillage seulement)', egal(s.achats, 820000), f(s.achats) + ' F');
  verifier('Solde 180 000 F, stock au cout 820 000 F, capital 1 000 000 F',
    egal(s.solde, 180000) && egal(s.valeurStock, 820000) && egal(s.capital, 1000000),
    `solde ${f(s.solde)}, stock ${f(s.valeurStock)}, capital ${f(s.capital)}`);
});

// ================================================================== 4

section('4. Ventes et partage du benefice');

await etape('Ouverture de la caisse', async () => {
  ctx.caisse = await ok('POST', '/pdv/caisses', { nom: 'Caisse principale', actif: true, utilisateurIds: [ctx.users.caissier.id] }, ctx.admin);
  ctx.session = await ok('POST', '/pdv/sessions', { caisseId: ctx.caisse.id, billettage: billettage(50000) }, ctx.gerant);
  verifier('Session ouverte par le gerant avec 50 000 F de fond', egal(ctx.session.fondInitial, 50000), ctx.session.numero);
});

await etape('Ventes', async () => {
  // Marges : fer 10 : 40 x (4 000 - 3 300) = 28 000 ; fer 8 : 30 x 500 = 15 000 ; fer 12 : 10 x 700 = 7 000
  //          ciment : 20 x 800 = 16 000 ; clous : 10 x 300 = 3 000.
  await vendre([['fer10', 25], ['ciment', 10]]);
  await vendre([['fer10', 15], ['fer8', 30]]);
  await vendre([['fer12', 10], ['clous', 10], ['ciment', 10]]);
  verifier('3 ventes en especes : 40 fer de 10, 30 fer de 8, 10 fer de 12, 20 sacs de ciment, 10 kg de clous', true);
});

await etape('Partage du benefice apres les ventes', async () => {
  const b = await benefices();
  const kossi = b.associes.find((x) => x.associeId === ctx.users.associe.id);
  // Marge du ferraillage 50 000 F -> 25 000 F pour l'associe ; marge totale 69 000 F -> 44 000 F pour l'entreprise.
  verifier('Marge brute totale 69 000 F', egal(b.margeBrute, 69000), f(b.margeBrute) + ' F');
  verifier('Marge du ferraillage 50 000 F, part de Kossi AGBEKO 25 000 F', kossi && egal(kossi.marge, 50000) && egal(kossi.part, 25000),
    kossi ? `marge ${f(kossi.marge)}, part ${f(kossi.part)}` : 'associe absent');
  verifier('Part de l\'entreprise 44 000 F (25 000 du ferraillage + 19 000 des autres produits)', egal(b.partEntreprise, 44000),
    f(b.partEntreprise) + ' F');
  const c = await compteSpecial();
  const s = c.compte.situation;
  // Le cout des ventes revient au compte : 40 x 3 300 + 30 x 2 500 + 10 x 4 800 = 255 000 F.
  verifier('Cout des ventes revenu au compte : 255 000 F ; solde 435 000 F ; capital toujours 1 000 000 F',
    egal(s.coutVentes, 255000) && egal(s.solde, 435000) && egal(s.capital, 1000000),
    `cout ${f(s.coutVentes)}, solde ${f(s.solde)}, stock ${f(s.valeurStock)}, capital ${f(s.capital)}`);
  const vue = await benefices(ctx.associe);
  verifier('L\'associe ne voit que sa part (25 000 F)', vue.vueAssocie && vue.associes.length === 1 && egal(vue.associes[0].part, 25000),
    `${vue.associes.length} ligne(s), part ${f(vue.associes[0]?.part)}`);
});

// ================================================================== 5

section('5. Nouveau prix d\'achat et de vente : lots FIFO');

await etape('Second arrivage de fer de 10, plus cher', async () => {
  // Il reste 60 barres du 1er lot a 3 300 F ; 100 barres arrivent a 3 600 F (360 000 F, payes par le compte).
  await commande([['fer10', 100, 3600]]);
  const l = (await lots('fer10')).filter((x) => Number(x.quantiteRestante) > 0);
  verifier('Deux lots ouverts : 60 x 3 300 F puis 100 x 3 600 F', l.length === 2,
    l.map((x) => `${f(x.quantiteRestante)} x ${f(x.coutUnitaire)}`).join(' / '));
  const s = (await compteSpecial()).compte.situation;
  verifier('Solde du compte : 435 000 - 360 000 = 75 000 F', egal(s.solde, 75000), f(s.solde) + ' F');
});

await etape('Nouveau prix de vente du fer de 10 : 4 500 F', async () => {
  const a = await ok('GET', `/pdv/articles/${ctx.art.fer10.id}`, undefined, ctx.admin);
  const m = await ok('PUT', `/pdv/articles/${ctx.art.fer10.id}`, { code: a.code, codeBarres: a.codeBarres, nom: a.nom,
    categorieId: a.categorieId, prixVente: 4500, prixAchat: a.prixAchat, unite: a.unite, suiviStock: a.suiviStock,
    seuilAlerte: a.seuilAlerte, actif: a.actif, image: a.image }, ctx.admin);
  ctx.prix.fer10 = 4500;
  verifier('Prix de vente passe de 4 000 a 4 500 F', egal(m.prixVente, 4500), f(m.prixVente) + ' F');
});

await etape('Vente qui traverse les deux lots', async () => {
  // 80 barres a 4 500 = 360 000 F ; cout FIFO 60 x 3 300 + 20 x 3 600 = 270 000 F ; marge 90 000 F.
  const v = await vendre([['fer10', 80]]);
  verifier('80 barres a 4 500 F = 360 000 F', egal(v.total, 360000), f(v.total) + ' F');
  const c = await ok('GET', `/pdv/ventes/${v.id}/couts`, undefined, ctx.admin);
  const ligne = c.lignes[0];
  verifier('Cout FIFO 270 000 F : 60 x 3 300 (1er lot) + 20 x 3 600 (2e lot)', egal(c.coutTotal, 270000) && ligne.lots.length === 2,
    ligne.lots.map((x) => `${f(x.quantite)} x ${f(x.coutUnitaire)}`).join(' + ') + ` = ${f(c.coutTotal)}`);
  verifier('Marge de la vente 90 000 F', egal(c.marge, 90000), `${f(c.marge)} F (${c.tauxMarge} %)`);
  const l = (await lots('fer10')).filter((x) => Number(x.quantiteRestante) > 0);
  verifier('Il reste un seul lot : 80 barres a 3 600 F', l.length === 1 && egal(l[0].quantiteRestante, 80),
    l.map((x) => `${f(x.quantiteRestante)} x ${f(x.coutUnitaire)}`).join(' / '));
});

await etape('Partage du benefice apres le changement de prix', async () => {
  const b = await benefices();
  const kossi = b.associes.find((x) => x.associeId === ctx.users.associe.id);
  // Ferraillage : 50 000 + 90 000 = 140 000 F -> 70 000 F chacun ; marge totale 159 000 F ; entreprise 70 000 + 19 000 = 89 000 F.
  verifier('Marge brute totale 159 000 F', egal(b.margeBrute, 159000), f(b.margeBrute) + ' F');
  verifier('Part de Kossi AGBEKO : 70 000 F (50 % de 140 000 F)', kossi && egal(kossi.part, 70000), f(kossi?.part) + ' F');
  verifier('Part de l\'entreprise : 89 000 F', egal(b.partEntreprise, 89000), f(b.partEntreprise) + ' F');
  const s = (await compteSpecial()).compte.situation;
  // Solde 75 000 + 270 000 = 345 000 F ; stock 70 fer 8 + 80 fer 10 + 40 fer 12 = 175 000 + 288 000 + 192 000 = 655 000 F.
  verifier('Compte Ferraillage : solde 345 000 F + stock 655 000 F = capital 1 000 000 F',
    egal(s.solde, 345000) && egal(s.valeurStock, 655000) && egal(s.capital, 1000000),
    `solde ${f(s.solde)}, stock ${f(s.valeurStock)}, capital ${f(s.capital)}`);
  noter("Le capital reste egal a l'apport : le compte ne recoit que le cout d'achat des ventes ; "
    + "la marge, elle, est partagee a part (50 % pour l'associe).");
});

// ================================================================== 6

section('6. Fonds de reserve et depenses');

await etape('Apport de l\'entreprise au fonds', async () => {
  const a = await ok('POST', '/pdv/fonds-reserve/apports', { montant: 100000, note: 'Dotation de l\'entreprise' }, ctx.admin);
  verifier('L\'entreprise verse 100 000 F au fonds', egal(a.montant, 100000), a.numero);
});

await etape('Apport de l\'associe au fonds, depuis sa part', async () => {
  // Sa part (70 000 F) lui est versee sur son sous-compte, puis il en apporte 30 000 F au fonds.
  const d = await ok('POST', '/pdv/associes/depots', { associeId: ctx.users.associe.id, montant: 70000, source: 'BANQUE',
    banque: 'Orabank', reference: 'BORD-AGBEKO-01', dateDepot: AUJOURDHUI, periode: AUJOURDHUI.slice(0, 7),
    note: 'Part du ferraillage' }, ctx.admin);
  const piece = new FormData();
  piece.append('fichier', new Blob([`%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n`], { type: 'application/pdf' }), 'bordereau.pdf');
  await ok('POST', `/pdv/associes/depots/${d.id}/piece`, piece, ctx.admin);
  await ok('POST', `/pdv/associes/depots/${d.id}/validation`, undefined, ctx.associe);
  const avant = await ok('GET', '/pdv/associes/compte', undefined, ctx.associe);
  verifier('Part de 70 000 F versee et confirmee par l\'associe', egal(avant.solde, 70000), `sous-compte ${f(avant.solde)} F`);
  await ok('POST', '/pdv/associes/compte/apports', { montant: 30000, note: 'Ma contribution au fonds' }, ctx.associe);
  const apres = await ok('GET', '/pdv/associes/compte', undefined, ctx.associe);
  verifier('Kossi AGBEKO apporte 30 000 F au fonds ; il lui reste 40 000 F', egal(apres.solde, 40000), `sous-compte ${f(apres.solde)} F`);
  const trop = await appel('POST', '/pdv/associes/compte/apports', { montant: 50000 }, ctx.associe);
  verifier('Refus : apporter plus que son sous-compte (50 000 F > 40 000 F)', trop.statut >= 400 && trop.statut < 500, trop.message);
});

await etape('Depenses payees par le fonds', async () => {
  const cats = await ok('GET', '/pdv/depenses/categories', undefined, ctx.admin);
  const cat = (Array.isArray(cats) ? cats : cats.content)[0];
  const e1 = await ok('GET', '/pdv/fonds-reserve', undefined, ctx.admin);
  verifier('Fonds : 130 000 F apportes (100 000 entreprise + 30 000 associe)', egal(e1.totalApports, 130000) && egal(e1.solde, 130000),
    `apports ${f(e1.totalApports)}, solde ${f(e1.solde)}`);
  const d = await ok('POST', '/pdv/depenses', { categorieId: cat.id, libelle: 'Reparation du portail du magasin', beneficiaire: 'Atelier Soudure Plus',
    montant: 50000, dateDepense: AUJOURDHUI, mode: 'RESERVE' }, ctx.admin);
  verifier('L\'admin paie 50 000 F de reparation par le fonds', egal(d.montant, 50000), `${d.numero} ${d.statutLibelle ?? d.statut ?? ''}`);
  const g = await appel('POST', '/pdv/depenses', { categorieId: cat.id, libelle: 'Achat d\'un extincteur', montant: 20000,
    dateDepense: AUJOURDHUI, mode: 'RESERVE' }, ctx.gerant);
  verifier('Le gerant demande 20 000 F au fonds : la depense attend l\'admin', g.statut < 300, `${g.statut} ${g.donnees?.statutLibelle ?? g.donnees?.statut ?? g.message}`);
  const trop = await appel('POST', '/pdv/depenses', { categorieId: cat.id, libelle: 'Toiture', montant: 200000, dateDepense: AUJOURDHUI,
    mode: 'RESERVE' }, ctx.admin);
  verifier('Refus : depense de 200 000 F au-dela du disponible', trop.statut >= 400 && trop.statut < 500, trop.message);
  const e2 = await ok('GET', '/pdv/fonds-reserve', undefined, ctx.admin);
  verifier('Fonds : solde 80 000 F, 20 000 F en attente, disponible 60 000 F',
    egal(e2.solde, 80000) && egal(e2.enAttente, 20000) && egal(e2.disponible, 60000),
    `solde ${f(e2.solde)}, en attente ${f(e2.enAttente)}, disponible ${f(e2.disponible)}`);
});

// ================================================================== compte rendu

const ko = resultats.filter((r) => !r.ok);
const lignes = [
  `# Jeu d'essai « associes, FIFO, fonds de reserve » — ${new Date().toLocaleString('fr-FR')}`,
  '',
  `- Entreprise : **${ctx.entreprise}** (administrateur ${ctx.emailAdmin}, mot de passe ${MDP}, code PIN des autres comptes 2468)`,
  `- Associe : ${ctx.users?.associe?.email ?? '?'} ; gerant : ${ctx.users?.gerant?.email ?? '?'} ; caissier : ${ctx.users?.caissier?.email ?? '?'}`,
  `- Resultat : ${resultats.length - ko.length} verifications reussies sur ${resultats.length}`,
  ''
];
let s = '';
for (const r of resultats) {
  if (r.section !== s) {
    s = r.section;
    lignes.push('', `## ${s}`, '');
    for (const n of notes.filter((x) => x.section === s)) { lignes.push(`> ${n.texte}`, ''); }
  }
  lignes.push(`- ${r.ok ? '✅' : '❌'} ${r.nom}${r.detail ? ' — ' + r.detail : ''}`);
}
const fichier = `${ICI}jeu-associes-${MARQUE}.md`;
writeFileSync(fichier, lignes.join('\n') + '\n', 'utf8');
console.log(`\n${resultats.length - ko.length}/${resultats.length} OK — compte rendu : ${fichier}`);
process.exit(ko.length ? 1 : 0);
