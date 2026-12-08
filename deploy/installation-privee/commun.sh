# Fonctions communes aux scripts de Nova (installation privee). Lu par les autres scripts.

NOVA="$(cd "$(dirname "$0")" && pwd)"
cd "$NOVA"

# Journal de l'API depuis son dernier demarrage (heure de Docker : aucun decalage d'horloge possible).
journal_api() {
  docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' nova-api)" nova-api 2>&1
}

# Attend que l'API ait demarre ; echoue si elle refuse de demarrer.
attendre_api() {
  i=0
  while [ $i -lt 90 ]; do
    if journal_api | grep -q "Started ParcAutoApplication"; then
      return 0
    fi
    # Echec : licence refusee, configuration incomplete, programme illisible.
    if journal_api | grep -q "Licence Nova refusee\|demarrage refuse\|APPLICATION FAILED\|Invalid or corrupt jarfile\|Unable to access jarfile\|Exception in thread \"main\""; then
      journal_api | grep "Licence Nova refusee\|demarrage refuse\|Description:\|jarfile\|Exception in thread" -A2 | head -8
      return 1
    fi
    sleep 4
    i=$((i + 1))
  done
  echo "L'API n'a pas demarre en 6 minutes : voir « docker compose logs api »."
  return 1
}

# Les journaux restent en ajout seul pour le role de l'API ; a refaire apres chaque migration.
proteger_journaux() {
  docker exec -i nova-postgres psql -q -v ON_ERROR_STOP=1 -U postgres -d nova < journaux-immuables.sql
}

# Licence en vigueur, lue dans le journal de l'API.
licence_en_vigueur() {
  journal_api | grep "Installation privee : licence" | tail -1 | sed 's/.*Installation privee : //'
}
