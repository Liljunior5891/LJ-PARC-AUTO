#!/bin/sh
# Installe une nouvelle licence (renouvellement, module ajoute ou retire) puis redemarre l'API.
# Usage : ./changer-licence.sh /chemin/LIC-AAAA-NNN.licence
# Si la nouvelle licence est refusee, l'ancienne est remise en place.
set -e
. "$(dirname "$0")/commun.sh"
[ -f "$1" ] || { echo "Usage : $0 /chemin/fichier.licence"; exit 1; }
grep -q '^NOVA1\.' "$1" || { echo "Ce fichier n'est pas une licence Nova."; exit 1; }
cp licence/nova.licence licence/nova.licence.ancienne
cp "$1" licence/nova.licence
chmod 644 licence/nova.licence
docker compose restart api
if attendre_api; then
  echo "Licence en vigueur : $(licence_en_vigueur)"
else
  echo "Licence refusee : l'ancienne est remise en place."
  mv licence/nova.licence.ancienne licence/nova.licence
  docker compose restart api
  attendre_api > /dev/null && echo "Licence precedente : $(licence_en_vigueur)"
  exit 1
fi
