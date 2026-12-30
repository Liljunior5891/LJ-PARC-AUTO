# Nova : carnet du projet

Plateforme SaaS de gestion par modules (parc, point de vente, hôtel, école, paie, comptabilité…). Détails d'architecture : README.md.

## Choix
- API Spring Boot dans `backend/`, écrans Angular dans `frontend/`, base PostgreSQL migrée par Flyway (`V<n>__*.sql`).
- Données cloisonnées par entreprise ; un point public trouve l'entreprise par un jeton ou un code.
- Codes QR : dessinés par `CodeQr` ; le logo vient des paramètres de l'entreprise.
- Point de vente : montants au franc le plus proche, ligne par ligne, même calcul à l'écran (`shared/montant.ts`) et au serveur (`Arrondis`) ; quantités à 3 décimales au plus ; coûts d'achat à 6 décimales.
- Consigne de l'utilisateur (2026-12-30) : agir sans demander d'autorisation dans tout le projet, sauf pour le déploiement.
- Comptage des espèces (« Par billettage » ou « Montant total ») : le même réglage vaut pour l'ouverture, la fermeture, la remise de recette, son recompte et le dépôt en banque.
- Une classe, une responsabilité. La caisse (`pages/pdv/caisse/`) sert de modèle : l'écran enchaîne les étapes, chaque sujet a sa classe à côté, `caisse.spec.ts` vérifie ce qui part au serveur.

## Démarrer, tester, déployer
- Local : `scripts/serveurs-local.ps1` (API 8085, écrans 4300). Il prend le jar `backend/target/parcauto-api-v*.jar` le plus récent.
- Ne pas lancer `mvn package` dans `backend/` pendant que l'API tourne : construire dans une copie.
- Tests : `mvn -o test` dans `backend/`, `npx tsc --noEmit -p tsconfig.app.json` et `npx ng test --watch=false --browsers=ChromeHeadless` dans `frontend/` (page d'essai commune : `src/app/testing/page-essai.ts`) ; `node tests/pdv-commerce/campagne.mjs` avec l'API en marche.
- Démo restaurant (« Le Baobab Nova ») : `bash scripts/demo/demo.sh` la crée ou la remet à zéro ; mot de passe dans `scripts/demo/.env` (ignoré par Git), photos et licences dans `scripts/demo/PHOTOS.md`.
- En ligne : https://nova.ljtechnologie.com ; mot de passe de la démo en ligne dans `scripts/demo/en-ligne.local` (ignoré par Git).
- `environment.ts` et `angular.json` portent des réglages propres au poste : ne pas les commiter.

## Fait
- 2026-12-22 : logo au milieu des codes QR des tables ; codes QR des chambres, commande au nom du séjour (V130).
- 2026-12-23 : école, badges à imprimer (élèves, professeurs, personnel) avec photo et code QR du matricule (V131).
- 2026-12-23 : école, gestion complète (V132) : pointage par badge, fin d'année, certificats, tableau de bord, paiement mobile money des parents (reversé sans commission), préinscription en ligne (`/inscription-ecole/<code>`), cahier de texte, cantine/transport, bibliothèque.
- 2026-12-23 : compte démo du point de vente, en local (V133) : 33 produits avec photos, un mois de ventes, vrais paiements et messages bloqués ; essais complets faits ; version en ligne le 2026-12-24 (tous les modules) ; compte démo créé et vérifié en ligne le même jour ; remise à zéro de nuit active (3 h 15, journal `/var/log/nova-demo.log` du serveur).
- 2026-12-28 : écran de caisse découpé (étape 1 sur 6 du plan « une classe, une responsabilité »), 21 essais de l'écran ajoutés ; suite : étape 2 ci-dessous.
- 2026-12-28 : étape 2 du plan : quatre grosses classes du serveur découpées par sujet (espace parent, abonnements, comptes financés, rapports du point de vente), réponses comparées avant/après, 17 essais ajoutés ; étape 3 ci-dessous.
- 2026-12-28 : caisse vide après le code PIN corrigée : les lectures refusées par le verrou repartent une fois le code saisi (`auth.interceptor.ts`).
- 2026-12-28 : étape 3 du plan : dépenses, trésorerie, fournisseurs, hôtel, commandes en ligne, examens, présence, comptabilité et documents PDF du commerce découpés par sujet, réponses comparées avant/après, 8 essais ajoutés ; restent les étapes 4 à 6 (points d'entrée, autres écrans, contrôle final).
- 2026-12-29 : étapes 4 à 6 du plan : points d'entrée du serveur, examens, commande de table, comptes financés, dépenses, carte, services des agences, cadre de l'application et menu (`layout/`), dix écrans dont les appels passent dans `core/services/` ; contrôle : 408 essais du serveur, 131 des écrans, campagne 90/90 ; reste la visite des écrans connectés. Ni poussé ni en ligne.
- 2026-12-29 : douze défauts de la revue corrigés (V134) : acompte ou abonnement payé sans réponse de PayGate toujours suivi, acomptes d'hôtel dans les reversements (`/hotel/reversements`), vente à crédit comptée une fois en comptabilité, TVA à date d'effet, fonds de réserve, encaissements simultanés, stock de la boutique, avance sur un bulletin préparé, plafonds d'envoi, reprise de l'installation privée. Écritures déjà fausses : « Rattraper la période ». Ni poussé ni en ligne.
- 2026-12-30 : rapport « Ventes des produits associés » (Rapports > Produits financés, administrateur seul) : ventes, marge, part, remboursé, disponible et solde des comptes d'achat ; erreur du menu (`shell.html`) qui bloquait la construction des écrans corrigée (`tsc` ne voit pas les gabarits : lancer aussi `npx ng build`). Titres des familles de rapports en bleu. Pas en ligne.
- 2026-12-30 : point de vente, montants à virgule corrigés (ventes, hors ligne, devis, retours, avoirs, parts des associés, quantités, coûts) ; anciennes ventes inchangées ; campagne 93/93. Pas en ligne.
- 2026-12-30 : « Montant total » appliqué aussi à la remise de recette, au recompte du gérant et au dépôt en banque (le billettage y restait exigé) ; réglage relu à chaque comptage. Pas en ligne.
- 2026-12-30 : point de vente, retour ou échange d'un produit vendu mais pas encore livré, sans livraison préalable (V135) : la fenêtre sépare « Livré au client » et « Pas encore livré » ; le non livré libère la réservation, avoir sur le compte du client ; stock de la caisse relu après un retour validé ; campagne 98/98. Pas en ligne.
- 2026-12-30 : treize défauts d'une seconde revue corrigés : paiement en ligne jamais clos sans réponse de PayGate, date de TVA déplaçable, retour sur une vente d'avant la comptabilité (et vente entièrement rendue), caisse réservée pendant une sortie d'espèces, bon de livraison annulable après un retour du non livré, files hors ligne (par paquets, plusieurs onglets, par utilisateur, remise reconnue par sa clé), départ d'hôtel, scripts de l'installation privée (syntaxe vérifiée seulement, à essayer sur un serveur) ; 137 essais des écrans, campagne 101/101. Pas en ligne.
