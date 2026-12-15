# Kit de salle Nova Examen

Le kit est un mini-PC qui fait tourner Nova dans la salle. Les élèves composent par le Wi-Fi du kit, sans internet. Le kit envoie les copies au serveur Nova dès qu'internet revient.

## Matériel (payé par l'établissement)

Pour une salle de 80 à 110 élèves :

- **Mini-PC** : 4 cœurs, 8 Go de mémoire, disque SSD de 256 Go, Linux (Ubuntu Server 24.04) et une prise réseau.
- **2 ou 3 bornes Wi-Fi professionnelles** (par exemple Ubiquiti UniFi, TP-Link Omada ou MikroTik), reliées au mini-PC par un switch.
  - Comptez une borne pour 40 à 50 appareils.
  - Un routeur Wi-Fi ordinaire décroche au-delà de 30 appareils.
- **Onduleur** (1000 VA ou plus) pour le mini-PC, le switch et les bornes. Il les fait tenir pendant les coupures de courant.
- **Facultatif :** une sortie internet (box ou clé 4G) branchée au mini-PC, pour l'envoi automatique des copies.

## Installation (une fois)

1. Installez Nova en installation privée sur le mini-PC (voir INSTALLATION.md), avec une licence qui comprend le module **EXAMEN**.
   - Laissez `DOMAINE` vide : Nova répond alors en `http://` sur l'adresse du kit.
2. Donnez au mini-PC une **adresse fixe** sur le réseau des bornes, par exemple `192.168.10.2`.
   - Le serveur DHCP des bornes distribue les autres adresses.
3. Activez la mise à l'heure automatique (NTP) du mini-PC tant qu'il a internet.
   - Pendant l'examen, l'heure du kit fait foi.
4. Connectez-vous avec le compte administrateur et changez le mot de passe provisoire.

## Avant chaque examen (avec internet)

1. Sur le serveur Nova, ouvrez **Examens → l'examen → Suivi**, puis le bouton **Sans internet**.
2. Cliquez sur **Paquet pour le kit de salle**. Ce bouton est réservé à l'administrateur et au professeur de l'examen.
3. Sur le kit, ouvrez **Examens → Kit de salle**, puis **Importer un paquet d'examen**.
4. Imprimez la page des codes (même fenêtre **Sans internet** du serveur). Les codes de prolongation sont les mêmes sur le kit et sur le serveur.
5. Affichez dans la salle le code QR de la page **Kit de salle**. Il ouvre l'espace élève du kit.
6. Imprimez les **fiches PIN** (bouton **Fiches PIN** de la page **Kit de salle**) et découpez-les. Chaque élève reçoit son matricule et un PIN à 6 chiffres qui ne vaut que sur le kit.

Le paquet contient le corrigé mais aucun mot de passe d'élève : gardez-le en lieu sûr et effacez-le après l'import.

Une fois le sujet téléchargé par des élèves ou le paquet du kit préparé, les questions de l'examen ne changent plus. Pour corriger une question avant l'examen, cliquez sur **Annuler les sujets téléchargés** (fenêtre **Sans internet** du serveur). Ensuite, importez un nouveau paquet sur le kit.

Un élève qui a déjà commencé l'examen en ligne n'est pas mis dans le paquet : il continue en ligne.

## Pendant l'examen

- Les élèves se connectent au Wi-Fi du kit et scannent le QR. Ils saisissent leur matricule et le PIN de leur fiche ; leur mot de passe habituel ne sert pas sur le kit.
- Le surveillant suit la salle depuis le kit (**Kit de salle → Suivi de la salle**). Il peut débloquer une copie, ajouter du temps ou donner un code de prolongation après une coupure (60 minutes rendues au plus par copie).
- La caméra ne fonctionne pas sur le kit : les navigateurs ne l'autorisent qu'en `https`.

## Après l'examen

- **Avec internet :** le kit envoie les copies toutes les 2 minutes, et ne renvoie que ce qui a changé. Le bouton **Envoyer au serveur** force un envoi immédiat. La page affiche, pour chaque examen :
  - les copies déjà sur le serveur ;
  - celles en attente ;
  - celles refusées, avec la raison.
- **Sans internet :** cliquez sur **Fichier des copies**, copiez le fichier sur une clé USB, puis importez-le sur le serveur (**Suivi → Sans internet → Importer des copies**).
- Sur le serveur, les copies du kit sont corrigées comme les autres. Un nouvel envoi du kit remplace la copie tant que la correction n'a pas commencé.
