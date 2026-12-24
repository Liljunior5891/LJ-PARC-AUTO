#!/usr/bin/env bash
# Restaurant de demonstration de Nova : cree le compte, ou le remet a zero s'il existe deja.
#   bash scripts/demo/demo.sh           cree ou remet a zero
#   bash scripts/demo/demo.sh --reset   remet a zero seulement (tache de nuit) : refuse si la demo n'existe pas
# Tache de nuit du serveur, a activer seulement apres accord (crontab) :
#   15 3 * * * CONTENEUR=... BASE=... UTILISATEUR=... bash <dossier>/demo.sh --reset >> /var/log/nova-demo.log 2>&1
# Base visee : celle du poste, sauf si CONTENEUR, BASE et UTILISATEUR sont donnes.
# Le mot de passe des comptes vient de scripts/demo/.env, ignore par Git, cree au premier lancement.
set -euo pipefail
cd "$(dirname "$0")"
CONTENEUR=${CONTENEUR:-parcauto-postgres} BASE=${BASE:-parcauto_saas} UTILISATEUR=${UTILISATEUR:-parcauto}
creer=oui; [ "${1:-}" = "--reset" ] && creer=non

if [ ! -f .env ]; then
    [ $creer = oui ] || { echo "Fichier .env absent" >&2; exit 1; }
    (umask 077; echo "DEMO_MOT_DE_PASSE=Demo-$(head -c 64 /dev/urandom | base64 | tr -dc 'a-km-zA-HJ-NP-Z2-9' | head -c 12)" > .env)
fi
mdp=$(sed -n 's/^DEMO_MOT_DE_PASSE=//p' .env | tr -d '\r')
[[ $mdp =~ ^[A-Za-z0-9-]{12,60}$ ]] || { echo "Mot de passe de .env : 12 a 60 lettres, chiffres ou tirets" >&2; exit 1; }

{
    echo "begin; set local client_min_messages = warning; set local timezone = 'UTC';"
    echo "set local demo.creer = '$creer';"
    echo "select pg_advisory_xact_lock(hashtext('nova-demo'));"
    # Hachage du mot de passe dans un schema temporaire, retire aussitot.
    echo "create schema demo_outil; create extension pgcrypto schema demo_outil;"
    echo "create temp table demo_mdp on commit drop as select demo_outil.crypt('$mdp', demo_outil.gen_salt('bf', 10)) as hache;"
    echo "drop extension pgcrypto; drop schema demo_outil;"
    echo "create temp table demo_image (nom text primary key, donnees text not null) on commit drop;"
    echo "copy demo_image from stdin;"
    for f in images/*.jpg; do
        printf '%s\tdata:image/jpeg;base64,%s\n' "$(basename "$f" .jpg)" "$(base64 "$f" | tr -d '\r\n')"
    done
    echo '\.'
    cat demo.sql
    echo "commit;"
} | docker exec -i "$CONTENEUR" psql -q -tA -v ON_ERROR_STOP=1 -U "$UTILISATEUR" -d "$BASE" | sed '/^$/d'
