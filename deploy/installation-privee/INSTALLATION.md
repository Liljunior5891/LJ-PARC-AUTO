# Installer Nova chez un client

Cette notice installe Nova sur le serveur d'un client (**installation privée**) :
- une seule entreprise ;
- les modules prévus par sa licence ;
- ni inscription, ni abonnement en ligne.

## 1. Ce qu'il faut

- **Serveur :** un serveur Linux (Ubuntu ou Debian conseillés), avec **Docker** et **Docker Compose** :
  - 2 cœurs ;
  - 4 Go de mémoire ;
  - 40 Go de disque.
- **Licence :** le **fichier de licence** fourni par l'éditeur, `LIC-AAAA-NNN.licence`.
- **Accès depuis internet (HTTPS) :**
  - un **nom de domaine**, par exemple `nova.client.com`, qui pointe vers l'adresse du serveur ;
  - les ports 80 et 443 ouverts.

  Le certificat est obtenu et renouvelé automatiquement.
- **Réseau local seulement :** pas besoin de nom de domaine, le site est servi en HTTP. L'application ne s'installe alors pas sur les téléphones : l'installation exige le HTTPS.

Installer Docker sur Ubuntu ou Debian, si besoin :

```sh
curl -fsSL https://get.docker.com | sh
```

## 2. Copier le paquet et la licence

Le paquet `nova-privee-AAAA-MM-JJ.tar.gz` est produit par `scripts/construire-livraison-privee.ps1`. Copiez-le sur le serveur, par exemple dans `/opt` :

```sh
cd /opt
tar xzf nova-privee-AAAA-MM-JJ.tar.gz        # cree /opt/nova
cd /opt/nova
cp /chemin/LIC-AAAA-NNN.licence licence/nova.licence
```

## 3. Installer

```sh
sh installer.sh "Nom de l'entreprise" admin@client.com nova.client.com
```

Le nom de domaine, 3e argument, est facultatif. Sans lui, le site répond en HTTP sur l'adresse du serveur.

Le script :
1. crée les secrets, une seule fois, dans `.env` et `api.env`, lisibles par root seul ;
2. démarre la base, l'API et le site ;
3. crée l'entreprise, son administrateur et les modules de la licence.

**Notez l'identifiant et le mot de passe provisoire affichés à la fin :** ils ne sont montrés qu'une fois. L'administrateur change ce mot de passe à sa première connexion.

Si l'installation s'arrête en route (licence refusée, port occupé…), corrigez la cause puis relancez la même commande : elle reprend où elle en était, avec les mêmes secrets.

Ouvrez ensuite l'adresse du site : elle mène directement à la page de connexion.

## 4. Premiers réglages (administrateur)

1. **Mon compte** : nouveau mot de passe.
2. **Administration › Paramétrage** : nom, logo, adresse et téléphone de la société. Ils figurent sur les tickets, factures et rapports.
3. **Administration › Utilisateurs** : comptes du personnel (gérants, caissiers…).
4. **Administration › Modules** : la licence y est affichée, avec ses modules et sa date de fin.

## 5. Licence

La licence fixe les modules et la date de fin.
- **30 jours avant l'échéance :** un bandeau prévient les utilisateurs.
- **Échéance passée :** tout fonctionne encore 7 jours.
- **Ensuite :** Nova passe en **lecture seule**. Tout se consulte, mais plus rien ne se saisit, jusqu'à l'installation d'une nouvelle licence.

Pour installer une nouvelle licence (renouvellement, ou module ajouté ou retiré) :

```sh
sh changer-licence.sh /chemin/LIC-AAAA-NNN.licence
```

Si la nouvelle licence est refusée (fichier abîmé ou modifié), l'ancienne est remise en place. Un module retiré de la licence est désactivé, et ses données sont conservées.

**Ne modifiez jamais le fichier de licence** : la moindre retouche l'invalide, et Nova refuse de démarrer.

## 6. Site de présentation (facultatif)

L'éditeur peut livrer, à côté de Nova, un **site de présentation** sur mesure pour le client : une page ou plus, en HTML, CSS et images. Il est servi à l'adresse principale (`https://nova.client.com`), et Nova reste accessible sur `/connexion`.

```sh
sh changer-site.sh /chemin/site-client.tar.gz     # ou un .zip, ou un dossier
```

- Le site doit avoir un `index.html` à sa racine. Ses liens vers l'accueil doivent viser `/` et non `index.html`.
- L'ancien site est gardé dans `site.ancien`. Le changement est immédiat, sans redémarrage.
- Pour le retirer : `sh changer-site.sh --retirer`. L'adresse principale mène alors à la connexion.
- Certaines adresses sont réservées à Nova et ne peuvent pas venir du site :
  - `/api`, `/ws` et `/connexion` ;
  - les pages de l'application ;
  - les fichiers de Nova (`favicon.ico`, `sw.js`, `manifest.webmanifest`, `icones/`…).
- L'application installée sur un téléphone ouvre toujours Nova, jamais le site.
- Les mises à jour de Nova ne touchent pas au site, et il est compris dans les sauvegardes.

## 7. Sauvegardes

`sauvegarde.sh` sauvegarde la base, les justificatifs, la licence et le site, et garde 14 jours de sauvegardes dans `sauvegardes/`. Pour la lancer chaque nuit :

```sh
crontab -e
30 2 * * * /opt/nova/sauvegarde.sh >> /opt/nova/sauvegardes/journal.log 2>&1
```

**Recopiez régulièrement le dossier `sauvegardes/` hors du serveur** : disque externe, autre serveur ou stockage en ligne. Une sauvegarde restée sur le serveur disparaît avec lui.

Pour restaurer une sauvegarde :

```sh
docker compose stop api
docker exec -i nova-postgres pg_restore -U postgres -d nova --clean --if-exists < sauvegardes/nova-AAAA-MM-JJ_HHMMSS.dump
tar xzf sauvegardes/documents-AAAA-MM-JJ_HHMMSS.tgz -C data documents
tar xzf sauvegardes/documents-AAAA-MM-JJ_HHMMSS.tgz site      # site de présentation, s'il y en a un
docker compose start api
sh -c '. ./commun.sh; proteger_journaux'
```

## 8. Mettre à jour

L'éditeur fournit un nouveau paquet `nova-privee-AAAA-MM-JJ.tar.gz`. Copiez-le sur le serveur, puis :

```sh
cd /opt/nova
sh mettre-a-jour.sh /chemin/nova-privee-AAAA-MM-JJ.tar.gz
```

Le script :
1. sauvegarde la base ;
2. remplace l'application, en gardant l'ancienne dans `app.ancien` ;
3. redémarre Nova : les changements de la base passent tout seuls ;
4. vérifie que Nova a bien démarré.

Si la nouvelle version ne démarre pas, l'ancienne est remise en service. Les secrets, les données et la licence ne sont jamais touchés.

## 9. Dépannage

| Problème | À vérifier |
|---|---|
| Le site ne répond pas | `docker compose ps` : les 3 services doivent être `running`. |
| « Licence Nova refusée » | `docker compose logs api`. Le fichier `licence/nova.licence` doit être celui fourni par l'éditeur, sans retouche. |
| Lecture seule | La licence a expiré : demandez-en une nouvelle à l'éditeur (section 5). |
| Certificat HTTPS absent | Le domaine pointe-t-il vers le serveur ? Les ports 80 et 443 sont-ils ouverts ? Voir `docker compose logs web`. |
| Ports 80/443 déjà pris | Changez `PORT_HTTP` et `PORT_HTTPS` dans `.env`, puis `docker compose up -d`. |
| Mot de passe administrateur perdu | Un autre administrateur le réinitialise dans Utilisateurs ; sinon, contactez l'éditeur. |
