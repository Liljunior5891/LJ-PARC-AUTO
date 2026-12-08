#!/bin/sh
# Installe (ou remplace) le site de presentation du client, servi a l'adresse principale.
# Usage : ./changer-site.sh /chemin/site.tar.gz | /chemin/site.zip | /chemin/dossier
#         ./changer-site.sh --retirer        (l'adresse principale mene de nouveau a la connexion)
# Le site doit avoir un index.html a sa racine. L'ancien est garde dans site.ancien.
# Aucun redemarrage : le site change des que les fichiers sont en place.
set -e
. "$(dirname "$0")/commun.sh"
SOURCE="$1"
[ -n "$SOURCE" ] || { echo "Usage : $0 /chemin/site.tar.gz | site.zip | dossier   (ou --retirer)"; exit 1; }

if [ "$SOURCE" = "--retirer" ]; then
  rm -rf site.ancien
  [ -d site ] && mv site site.ancien
  mkdir -p site
  echo "Site retire (garde dans site.ancien) : l'adresse principale mene a la connexion de Nova."
  exit 0
fi

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
mkdir "$TMP/site"
if [ -d "$SOURCE" ]; then
  cp -a "$SOURCE"/. "$TMP/site/"
else
  case "$SOURCE" in
    *.tar.gz|*.tgz) tar xzf "$SOURCE" -C "$TMP/site" ;;
    *.zip) command -v unzip > /dev/null || { echo "unzip est absent (apt install unzip), ou fournissez un .tar.gz."; exit 1; }
           unzip -q "$SOURCE" -d "$TMP/site" ;;
    *) echo "Format non reconnu : dossier, .tar.gz ou .zip."; exit 1 ;;
  esac
fi

# Archive contenant un seul dossier (ex. site-client/index.html) : on descend dedans.
RACINE="$TMP/site"
if [ ! -f "$RACINE/index.html" ] && [ "$(ls -A "$RACINE" | wc -l)" -eq 1 ] && [ -d "$RACINE/$(ls -A "$RACINE")" ]; then
  RACINE="$RACINE/$(ls -A "$RACINE")"
fi
[ -f "$RACINE/index.html" ] || { echo "Site refuse : pas de index.html a la racine."; exit 1; }

# Adresses reservees a Nova : un fichier du site a ces endroits ne serait jamais servi.
for r in api ws connexion index.html sw.js manifest.webmanifest; do
  [ "$r" = index.html ] && continue
  [ -e "$RACINE/$r" ] && echo "Attention : « $r » est reserve a Nova, ce fichier du site ne sera pas servi."
done

rm -rf site.ancien site.nouveau
cp -a "$RACINE" site.nouveau
chmod -R a+rX site.nouveau
[ -d site ] && mv site site.ancien
mv site.nouveau site
echo "Site installe ($(find site -type f | wc -l) fichiers). L'ancien est garde dans site.ancien."
echo "Adresse principale : le site ; application : /connexion."
