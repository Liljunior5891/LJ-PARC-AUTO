#!/bin/sh
# Premiere installation de Nova chez un client.
# Usage : ./installer.sh "Nom de l'entreprise" admin@client.com [nova.client.com]
#   3e argument facultatif : sans nom de domaine, le site est servi en HTTP (reseau local).
#   Ports autres que 80/443 : PORT_HTTP=8080 PORT_HTTPS=8443 sh installer.sh ...
# Avant : deposer la licence fournie par l'editeur dans licence/nova.licence.
set -e
. "$(dirname "$0")/commun.sh"
umask 077

[ -n "$1" ] && [ -n "$2" ] || { echo "Usage : $0 \"Nom de l'entreprise\" email-admin [nom-de-domaine]"; exit 1; }
command -v openssl > /dev/null || { echo "openssl est absent : installez-le (apt install openssl)."; exit 1; }
command -v docker > /dev/null || { echo "Docker est absent : installez Docker et Docker Compose d'abord."; exit 1; }
docker compose version > /dev/null 2>&1 || { echo "Docker Compose est absent (docker compose version)."; exit 1; }
[ -f licence/nova.licence ] || { echo "Licence absente : deposez le fichier fourni par l'editeur dans $NOVA/licence/nova.licence"; exit 1; }
[ -f app/nova-api.jar ] || { echo "Paquet incomplet : app/nova-api.jar manque."; exit 1; }
if [ -f .installe ]; then
  echo "Nova est deja installe ici. Pour une nouvelle version : ./mettre-a-jour.sh"
  exit 1
fi
REPRISE=""
if [ -d data/postgres ] && [ -n "$(ls -A data/postgres 2>/dev/null)" ]; then
  # La base a ete creee avec les secrets de ces fichiers : sans eux, elle est illisible.
  [ -f .env ] && [ -f api.env ] || { echo "Une base existe (data/postgres) mais ses secrets (.env, api.env) manquent : contactez l'editeur."; exit 1; }
  echo "Une installation precedente n'est pas allee au bout : elle reprend avec ses reglages (.env, api.env)."
  REPRISE=1
fi

alea() { openssl rand -base64 "$1" | tr -d '\r\n/+=' ; }
if [ ! -f .env ]; then
  PORT_HTTP=${PORT_HTTP:-80}; PORT_HTTPS=${PORT_HTTPS:-443}
  if [ -n "$3" ]; then
    DOMAINE="$3"; ADRESSE="https://$3"
    [ "$PORT_HTTPS" = 443 ] || ADRESSE="$ADRESSE:$PORT_HTTPS"
  else
    # Adresse du serveur sur le reseau local (hostname -I n'existe pas partout).
    IP=$(hostname -I 2>/dev/null | cut -d' ' -f1)
    [ -n "$IP" ] || IP=$(ip -4 route get 1.1.1.1 2>/dev/null | sed -n 's/.*src \([0-9.]*\).*/\1/p')
    case "$IP" in *[!0-9.]*) IP="" ;; esac
    DOMAINE=":80"; ADRESSE="http://${IP:-localhost}"
    [ "$PORT_HTTP" = 80 ] || ADRESSE="$ADRESSE:$PORT_HTTP"
  fi
  cat > .env <<FIN
POSTGRES_PASSWORD=$(alea 36)
NOVA_OWNER_PASSWORD=$(alea 36)
NOVA_APP_PASSWORD=$(alea 36)
DOMAINE=$DOMAINE
ADRESSE_PUBLIQUE=$ADRESSE
PORT_HTTP=$PORT_HTTP
PORT_HTTPS=$PORT_HTTPS
FIN
fi
if [ ! -f api.env ]; then
  MDP="Nova-$(alea 18)-7k"
  cat > api.env <<FIN
JWT_SECRET=$(openssl rand -base64 96 | tr -d '\r\n')
DEUX_FACTEURS_CLE=$(openssl rand -base64 48 | tr -d '\r\n')
WHATSAPP_CLE=$(openssl rand -base64 48 | tr -d '\r\n')
PRESENCE_CLE_PIN=$(openssl rand -base64 48 | tr -d '\r\n')
NOVA_ENTREPRISE=$1
NOVA_ADMIN_EMAIL=$2
NOVA_ADMIN_PASSWORD=$MDP
NIVEAU_LOG=INFO
FIN
fi
chmod 600 .env api.env
mkdir -p data/documents sauvegardes site
chmod +x ./*.sh initdb/*.sh

echo "Demarrage (premiere fois : creation de la base, une a deux minutes)..."
docker compose up -d
# Reprise : l'API deja en place garde le journal de son echec, elle doit repartir a neuf.
[ -z "$REPRISE" ] || docker compose restart api
attendre_api || { echo "Installation interrompue. Corrigez la cause ci-dessus, puis relancez la meme commande : elle reprendra."; exit 1; }
proteger_journaux
touch .installe
. ./.env
echo
echo "Nova est installe : $ADRESSE_PUBLIQUE"
echo "Licence : $(licence_en_vigueur)"
# Lus dans api.env : apres une reprise, ce sont ceux de la premiere tentative.
echo "Premiere connexion : $(sed -n 's/^NOVA_ADMIN_EMAIL=//p' api.env) / $(sed -n 's/^NOVA_ADMIN_PASSWORD=//p' api.env)"
echo "(mot de passe provisoire, a changer a la connexion ; il n'est affiche qu'une fois)"
echo "Pensez a programmer la sauvegarde de nuit (INSTALLATION.md, section 7)."
