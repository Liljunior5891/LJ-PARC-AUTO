#!/bin/sh
# Installe une nouvelle version de Nova a partir du paquet fourni par l'editeur.
# Usage : ./mettre-a-jour.sh /chemin/nova-privee-AAAA-MM-JJ.tar.gz
# Sauvegarde d'abord ; si la nouvelle version ne demarre pas, l'ancienne est remise en place.
# Secrets (.env, api.env), donnees (data/) et licence ne sont jamais touches.
set -e
. "$(dirname "$0")/commun.sh"
PAQUET="$1"
[ -f "$PAQUET" ] || { echo "Usage : $0 /chemin/nova-privee-AAAA-MM-JJ.tar.gz"; exit 1; }
case "$PAQUET" in /*) ;; *) PAQUET="$(pwd)/$PAQUET" ;; esac

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
tar xzf "$PAQUET" -C "$TMP"
NOUVEAU="$TMP/nova"
[ -f "$NOUVEAU/app/nova-api.jar" ] && [ -d "$NOUVEAU/app/front" ] || { echo "Paquet invalide : app/ incomplet."; exit 1; }
echo "Version installee : $(cat VERSION 2>/dev/null || echo inconnue)"
echo "Nouvelle version  : $(cat "$NOUVEAU/VERSION" 2>/dev/null || echo inconnue)"

# Reglages lus au demarrage : remplaces avant le redemarrage, gardes pour un retour arriere.
REGLAGES="docker-compose.yml Caddyfile journaux-immuables.sql"
# Scripts et notice : remplaces seulement une fois la nouvelle version en marche
# (par renommage : un script en cours d'execution n'est jamais reecrit).
SCRIPTS="commun.sh installer.sh sauvegarde.sh mettre-a-jour.sh changer-licence.sh changer-site.sh INSTALLATION.md VERSION"

echo "1/4 Sauvegarde"
./sauvegarde.sh

echo "2/4 Remplacement de l'application (l'ancienne est gardee dans app.ancien)"
# API arretee d'abord : un programme en marche ne lit jamais un fichier en cours de remplacement.
docker compose stop api
rm -rf app.ancien
cp -a app app.ancien
mkdir -p app.ancien/reglages
for f in $REGLAGES; do [ -f "$f" ] && cp "$f" app.ancien/reglages/; done
rm -rf app/front
cp -a "$NOUVEAU/app/front" app/front
cp "$NOUVEAU/app/nova-api.jar" app/nova-api.jar
for f in $REGLAGES; do [ -f "$NOUVEAU/$f" ] && cp "$NOUVEAU/$f" "$f"; done

# Dossier du site du client (installations anterieures a son arrivee).
mkdir -p site
echo "3/4 Redemarrage (les migrations de la base passent au demarrage)"
# Dans le « if » : un echec de docker mene au retour arriere, au lieu d'arreter le script (set -e).
if ! { docker compose up -d && docker compose restart web && attendre_api; }; then
  echo "La nouvelle version ne demarre pas : retour a la precedente."
  # Reglages d'abord : docker compose refuse toute commande si le nouveau fichier est invalide.
  for f in $REGLAGES; do if [ -f "app.ancien/reglages/$f" ]; then cp "app.ancien/reglages/$f" "$f"; fi; done
  docker compose stop api
  rm -rf app.ancien/reglages app
  mv app.ancien app
  docker compose up -d
  docker compose restart web
  if attendre_api; then
    echo "Ancienne version remise en service."
    echo "Si la nouvelle version a modifie la base avant d'echouer, restaurez la sauvegarde faite a l'etape 1 (INSTALLATION.md, section 7)."
  fi
  exit 1
fi

echo "4/4 Protection des journaux"
proteger_journaux
# Installations d'avant ce repere : installer.sh ne doit plus s'y relancer.
touch .installe
for f in $SCRIPTS; do
  if [ -f "$NOUVEAU/$f" ]; then
    cp "$NOUVEAU/$f" "$f.nouveau"
    mv -f "$f.nouveau" "$f"
  fi
done
chmod +x ./*.sh
echo "Mise a jour terminee : $(cat VERSION 2>/dev/null)"
echo "Licence : $(licence_en_vigueur)"
