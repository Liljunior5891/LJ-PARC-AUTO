#!/bin/sh
# Sauvegarde de Nova : base (pg_dump -Fc), justificatifs, licence et site du client, gardes 14 jours dans sauvegardes/.
# Chaque nuit (crontab) : 30 2 * * * /opt/nova/sauvegarde.sh >> /opt/nova/sauvegardes/journal.log 2>&1
# A recopier regulierement hors du serveur.
set -e
. "$(dirname "$0")/commun.sh"
D="$NOVA/sauvegardes"
J=$(date -u +%Y-%m-%d_%H%M%S)
umask 077
mkdir -p "$D"
docker exec nova-postgres pg_dump -U postgres -Fc nova > "$D/nova-$J.dump"
mkdir -p "$NOVA/site"
tar czf "$D/documents-$J.tgz" -C "$NOVA/data" documents -C "$NOVA" licence site
# Une sauvegarde vide ou illisible est une erreur.
docker exec -i nova-postgres pg_restore --list < "$D/nova-$J.dump" > /dev/null
find "$D" -name 'nova-*.dump' -mtime +14 -delete
find "$D" -name 'documents-*.tgz' -mtime +14 -delete
echo "$(date -u) sauvegarde nova-$J.dump ok ($(du -h "$D/nova-$J.dump" | cut -f1))"
