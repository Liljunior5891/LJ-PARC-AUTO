// Emet la licence d'une installation privee de Nova, signee avec la cle privee de l'editeur.
//
//   node outils/licences/generer-licence.mjs --client "Quincaillerie Dupont" \
//        --modules POINT_DE_VENTE:MATERIAUX,PRESENCE --jusqu-au 2027-12-31
//
//   --client    nom du client (affiche dans l'application)
//   --modules   modules, avec le type d'activite de ceux qui se declinent
//               (GESTION_PARC, POINT_DE_VENTE:BOUTIQUE|RESTAURATION|MATERIAUX, MARKETPLACE,
//               AGENCES, PRESENCE, EXAMEN)
//   --jusqu-au  date de fin (AAAA-MM-JJ) ; absente : licence sans fin
//   --sortie    fichier a ecrire (par defaut : <dossier des licences>/<numero>.licence)
//
// Chaque licence emise est notee dans registre.csv, a cote de la cle privee.
// Le client depose le fichier sur son serveur (NOVA_LICENCE_FICHIER) et redemarre Nova.

import { createPrivateKey, sign } from 'node:crypto';
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';

const MODULES = {
  GESTION_PARC: [], POINT_DE_VENTE: ['BOUTIQUE', 'RESTAURATION', 'MATERIAUX'], MARKETPLACE: [],
  AGENCES: [], PRESENCE: [], EXAMEN: []
};

const dossier = process.env.NOVA_LICENCES ?? join(homedir(), '.nova-licences');
const args = Object.fromEntries(process.argv.slice(2).reduce((acc, a, i, t) => {
  if (a.startsWith('--')) acc.push([a.slice(2), t[i + 1] && !t[i + 1].startsWith('--') ? t[i + 1] : '']);
  return acc;
}, []));

function arreter(message) {
  console.error('Licence non emise : ' + message);
  process.exit(1);
}

const client = (args.client ?? '').trim();
if (!client) arreter('--client est obligatoire');
const modules = (args.modules ?? '').split(',').map((m) => m.trim().toUpperCase()).filter(Boolean);
if (!modules.length) arreter('--modules est obligatoire');
for (const m of modules) {
  const [code, variante] = m.split(':');
  if (!(code in MODULES)) arreter(`module inconnu « ${code} »`);
  if (variante && !MODULES[code].includes(variante)) arreter(`type d'activite inconnu « ${variante} » pour ${code}`);
}
const jusquAu = args['jusqu-au'] || null;
if (jusquAu && (!/^\d{4}-\d{2}-\d{2}$/.test(jusquAu) || isNaN(Date.parse(jusquAu)))) arreter('--jusqu-au au format AAAA-MM-JJ');
const fichierCle = join(dossier, 'cle-privee.pem');
if (!existsSync(fichierCle)) arreter(`cle privee introuvable (${fichierCle}) : lancez creer-cles.mjs`);

const registre = join(dossier, 'registre.csv');
const annee = new Date().getFullYear();
const deja = existsSync(registre) ? readFileSync(registre, 'utf8').split('\n').filter((l) => l.startsWith(`LIC-${annee}-`)).length : 0;
const numero = `LIC-${annee}-${String(deja + 1).padStart(3, '0')}`;
const emiseLe = new Date().toISOString().slice(0, 10);

const contenu = { v: 1, numero, client, modules, emiseLe, valableJusqu: jusquAu };
const corps = Buffer.from(JSON.stringify(contenu)).toString('base64url');
const signature = sign(null, Buffer.from(corps), createPrivateKey(readFileSync(fichierCle))).toString('base64url');

const texte = [
  `# Licence Nova ${numero}`,
  `# Client : ${client}`,
  `# Modules : ${modules.join(', ')}`,
  `# Valable jusqu'au : ${jusquAu ?? 'sans fin'}`,
  `# Emise le : ${emiseLe}`,
  '# Ne pas modifier : toute retouche invalide la licence.',
  `NOVA1.${corps}.${signature}`,
  ''
].join('\n');

const sortie = args.sortie || join(dossier, `${numero}.licence`);
writeFileSync(sortie, texte);
if (!existsSync(registre)) writeFileSync(registre, 'numero;client;modules;emise_le;valable_jusqu\n');
appendFileSync(registre, `${numero};${client.replace(/;/g, ',')};${modules.join(' ')};${emiseLe};${jusquAu ?? ''}\n`);
console.log(`Licence ${numero} ecrite : ${sortie}`);
