# Nova : carnet du projet

Plateforme SaaS de gestion par modules (parc, point de vente, hôtel, école, paie, comptabilité…). Détails d'architecture : README.md.

## Choix
- API Spring Boot dans `backend/`, écrans Angular dans `frontend/`, base PostgreSQL migrée par Flyway (`V<n>__*.sql`).
- Données cloisonnées par entreprise ; un point public trouve l'entreprise par un jeton ou un code.
- Codes QR : dessinés par `CodeQr` ; le logo vient des paramètres de l'entreprise.

## Démarrer, tester, déployer
- Local : `scripts/serveurs-local.ps1` (API 8085, écrans 4300). Il prend le jar `backend/target/parcauto-api-v*.jar` le plus récent.
- Ne pas lancer `mvn package` dans `backend/` pendant que l'API tourne : construire dans une copie.
- Tests : `mvn -o test` dans `backend/`, `npx tsc --noEmit -p tsconfig.app.json` dans `frontend/`.
- Démo restaurant (« Le Baobab Nova ») : `bash scripts/demo/demo.sh` la crée ou la remet à zéro ; mot de passe dans `scripts/demo/.env` (ignoré par Git), photos et licences dans `scripts/demo/PHOTOS.md`.
- `environment.ts` et `angular.json` portent des réglages propres au poste : ne pas les commiter.

## Fait
- 2026-12-22 : logo au milieu des codes QR des tables ; codes QR des chambres, commande au nom du séjour (V130).
- 2026-12-23 : école, badges à imprimer (élèves, professeurs, personnel) avec photo et code QR du matricule (V131).
- 2026-12-23 : école, gestion complète (V132) : pointage par badge, fin d'année, certificats, tableau de bord, paiement mobile money des parents (reversé sans commission), préinscription en ligne (`/inscription-ecole/<code>`), cahier de texte, cantine/transport, bibliothèque.
- 2026-12-23 : compte démo du point de vente, en local (V133) : 33 produits avec photos, un mois de ventes, vrais paiements et messages bloqués ; essais complets faits ; remise à zéro de nuit prête mais non activée ; mise en ligne à faire après accord.
