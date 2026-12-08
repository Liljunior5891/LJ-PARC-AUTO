// Cree la paire de cles qui signe les licences des installations privees de Nova.
//
//   node outils/licences/creer-cles.mjs
//
// La cle PRIVEE reste chez l'editeur, hors du depot et de tout serveur client :
// qui la detient peut fabriquer n'importe quelle licence. Sauvegardez-la (cle USB,
// coffre de mots de passe) : perdue, plus aucune licence ne peut etre emise pour les
// installations deja livrees.
// La cle PUBLIQUE, affichee a la fin, se recopie dans Licence.java (CLE_PUBLIQUE).

import { generateKeyPairSync } from 'node:crypto';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';

const dossier = process.env.NOVA_LICENCES ?? join(homedir(), '.nova-licences');
const fichier = join(dossier, 'cle-privee.pem');
if (existsSync(fichier)) {
  console.error(`Une cle existe deja : ${fichier}. La remplacer invaliderait toutes les licences emises.`);
  process.exit(1);
}
mkdirSync(dossier, { recursive: true });
const { privateKey, publicKey } = generateKeyPairSync('ed25519');
writeFileSync(fichier, privateKey.export({ type: 'pkcs8', format: 'pem' }), { mode: 0o600 });
const publique = publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
writeFileSync(join(dossier, 'cle-publique.txt'), publique + '\n');
console.log(`Cle privee : ${fichier} (a sauvegarder, a ne jamais transmettre)`);
console.log(`Cle publique (a mettre dans Licence.java) :\n${publique}`);
