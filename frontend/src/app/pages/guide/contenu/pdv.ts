import { GuideModule } from './types';

const IMG = '/aide/pdv/';
const ENCADREMENT = ['ADMIN', 'GERANT'] as const;
const COMMERCE = ['BOUTIQUE', 'MATERIAUX'];
const MATERIAUX = ['MATERIAUX'];
const RESTAURANT = ['RESTAURATION'];

/** Guide du Point de vente : caisse, stock, achats, dépenses et rapports. */
export const GUIDE_PDV: GuideModule = {
  module: 'POINT_DE_VENTE',
  titre: 'Point de vente',
  intro: 'Le Point de vente encaisse les ventes au comptoir et suit le stock, les achats aux fournisseurs, les dépenses et la marge. '
    + 'Le caissier travaille sur l\'écran de caisse ; le gérant ouvre et ferme les caisses, valide les retours et suit l\'activité ; '
    + 'l\'administrateur règle le catalogue et les options.',
  chapitres: [
    {
      id: 'ecran-caisse',
      titre: 'L\'écran de caisse',
      resume: 'Les produits à gauche, la commande en cours à droite : tout se fait au doigt, à la souris ou au clavier.',
      profils: ['CAISSIER', 'SERVEUR', ...ENCADREMENT],
      variantes: COMMERCE,
      rubriques: [
        {
          titre: 'Se repérer',
          etapes: [
            'En haut, la recherche (touche F2) accepte un nom, un code ou le code-barres lu à la douchette.',
            'En dessous, les catégories filtrent les tuiles. Chaque tuile donne le prix, l\'unité et le stock restant.',
            'À droite, la commande en cours, le client éventuel et le total à payer.',
            'Les boutons Commandes, Retour / échange et Devis ouvrent l\'historique de la caisse, les retours et les devis en cours.'
          ],
          image: { src: IMG + 'caisse.webp', legende: 'Écran de caisse en mode sombre : les tuiles des produits et la commande en cours.' },
          conseils: [
            'Le cadenas en haut à droite verrouille l\'écran pendant une absence ; votre code PIN le rouvre.',
            'Le bouton plein écran replie le menu pour ne garder que la caisse.'
          ]
        }
      ]
    },
    {
      id: 'vendre',
      titre: 'Encaisser une vente',
      resume: 'Touchez les produits, vérifiez la commande, encaissez : deux gestes pour une vente au comptant.',
      profils: ['CAISSIER', 'SERVEUR', ...ENCADREMENT],
      variantes: COMMERCE,
      rubriques: [
        {
          titre: 'Composer la commande',
          etapes: [
            'Touchez une tuile pour ajouter le produit ; touchez-la encore pour en ajouter un autre. Les boutons − et + corrigent la quantité.',
            'Pour plusieurs pièces d\'un coup, tapez la quantité suivie d\'une étoile dans la recherche, puis le produit : « 3* » puis la tuile.',
            'Un produit vendu sous plusieurs unités (sac ou tonne de ciment) demande l\'unité à la première touche.'
          ],
          image: { src: IMG + 'caisse-unite.webp', legende: 'Choix de l\'unité : le sac au détail ou la tonne de 20 sacs à son propre prix.' }
        },
        {
          titre: 'Encaisser',
          etapes: [
            'Touchez « Encaisser » ou appuyez sur F9.',
            'Choisissez le moyen de paiement : espèces (F6), mobile money (F7), carte (F8) ou autre.',
            'En espèces, tapez la somme reçue ou touchez un montant rapide : la monnaie à rendre s\'affiche.',
            'Validez avec F9 ou Entrée. Le ticket s\'imprime si l\'option est cochée, et la caisse passe au client suivant.'
          ],
          image: { src: IMG + 'caisse-encaissement.webp', legende: 'Encaissement en espèces : 20 000 F reçus pour 16 200 F, 3 800 F à rendre.' },
          conseils: [
            'Mobile money : notez la référence de la transaction pour la retrouver lors du contrôle de la caisse.',
            'Pour baisser le prix d\'un seul produit, touchez « Remise » sur sa ligne du panier (en francs ou en %). La remise sur tout le ticket se saisit dans la fenêtre d\'encaissement. Décochez « Afficher les remises » pour n\'imprimer que les prix nets.',
            'Un produit en rupture ou déjà réservé demande une confirmation : la vente est payée et livrée à l\'arrivage.'
          ]
        },
        {
          titre: 'Retrouver une commande et réimprimer',
          texte: 'Le bouton Commandes liste les ventes de votre session. Ouvrez-en une pour réimprimer le ticket, la facture ou le bon de livraison.',
          image: { src: IMG + 'caisse-commandes.webp', legende: 'Commandes de la caisse : montant, client et moyen de paiement de chaque vente.' }
        }
      ]
    },
    {
      id: 'caisse-en-ligne',
      titre: 'Les commandes en ligne à la caisse',
      resume: 'Les commandes de la boutique arrivent à la caisse : on les accepte, on les prépare, on les encaisse à la remise.',
      profils: ['ADMIN', 'GERANT', 'CAISSIER'],
      variantes: COMMERCE,
      avecUnDesModules: ['MARKETPLACE'],
      rubriques: [
        {
          titre: 'Accepter, préparer, encaisser',
          etapes: [
            'Le bouton « 🌐 En ligne » de la caisse affiche le nombre de commandes en attente ; il se colore quand une nouvelle arrive.',
            '« Accepter » ou « Refuser » (avec un motif). Le client voit la réponse sur sa page de suivi.',
            'Une fois la commande rassemblée : « Prête ».',
            'Quand le client vient la chercher, ou au retour du livreur : « Encaisser et remettre ». Le ticket est enregistré comme une vente en ligne.'
          ],
          image: { src: '/aide/marketplace/pdv-caisse.webp', legende: 'Les commandes en ligne de la caisse : deux nouvelles à accepter.' }
        }
      ]
    },
    {
      id: 'credit',
      titre: 'Vendre à un client, à crédit ou en livraison différée',
      resume: 'Avec la fiche du client, la vente peut être payée en partie, livrée plus tard ou réglée avec son argent déposé.',
      profils: ['CAISSIER', ...ENCADREMENT],
      variantes: MATERIAUX,
      rubriques: [
        {
          titre: 'Choisir ou créer le client',
          etapes: [
            'Dans « Client », tapez le nom, le téléphone ou le code du client, puis choisissez-le dans la liste.',
            'Nouveau client : « + Fiche ». Nova signale une fiche existante au même nom ou au même téléphone.'
          ]
        },
        {
          titre: 'Vendre à crédit',
          etapes: [
            'Encaissez (F9), puis choisissez « À crédit / acompte ».',
            'Saisissez l\'acompte versé maintenant : il doit atteindre le minimum réglé (20 % par exemple).',
            'Nova affiche le reste dû et son échéance. « Valider à crédit » enregistre la dette sur le compte du client.'
          ],
          image: { src: IMG + 'caisse-credit.webp', legende: 'Vente à crédit à Batir Plus SARL : acompte de 20 %, reste dû à 30 jours.' },
          conseils: [
            'La vente est refusée si elle dépasse le plafond de crédit du client.',
            'Le client qui a déposé de l\'argent d\'avance peut payer avec : tuile « Compte client ».'
          ]
        },
        {
          titre: 'Livrer plus tard',
          texte: 'Dans la fenêtre d\'encaissement, « Reste à livrer » indique ce que le client emporte maintenant. Le reste est réservé '
            + 'à son nom et apparaît dans Clients > Reste à livrer, d\'où le gérant le remet en une ou plusieurs fois.'
        }
      ]
    },
    {
      id: 'retour',
      titre: 'Reprendre une marchandise',
      resume: 'Le client rapporte un article : le caissier enregistre le retour, le gérant le valide et la valeur va sur le compte du client.',
      profils: ['CAISSIER', ...ENCADREMENT],
      variantes: MATERIAUX,
      rubriques: [
        {
          titre: 'Enregistrer le retour',
          etapes: [
            'Bouton « Retour / échange », puis tapez le numéro de la vente (sur le ticket ou la facture) et « Chercher ».',
            'Pour chaque article rapporté, indiquez la quantité et son état : bon état (revient en stock) ou abîmé.',
            'Choisissez la fiche du client et le motif, puis « Enregistrer le retour ».'
          ],
          image: { src: IMG + 'caisse-retour.webp', legende: 'Retour de marchandise : la vente retrouvée par son numéro, article par article.' },
          conseils: [
            'Rien ne bouge avant la validation du gérant : ni le stock, ni l\'avoir.',
            'L\'échange n\'est possible que pendant le délai réglé après la vente (7 jours par exemple).'
          ]
        },
        {
          titre: 'Valider ou refuser (gérant)',
          texte: 'Menu Ventes > Retours et échanges, onglet « En attente » : « Valider » remet l\'article en stock et crédite le compte du client ; '
            + '« Refuser » demande un motif, que le client verra. Le client paie ensuite son échange à la caisse avec « Compte client ».',
          image: { src: IMG + 'retours.webp', legende: 'Retours en attente de la validation du gérant.' }
        }
      ]
    },
    {
      id: 'devis',
      titre: 'Faire un devis',
      resume: 'Un devis se compose à la caisse comme une vente, s\'imprime pour le client et s\'encaisse plus tard à ses prix.',
      profils: ['CAISSIER', ...ENCADREMENT],
      variantes: MATERIAUX,
      rubriques: [
        {
          titre: 'Établir et encaisser un devis',
          etapes: [
            'Composez la commande et choisissez le client, puis « Enregistrer en devis » au lieu d\'encaisser.',
            'Le devis s\'imprime avec sa date de validité.',
            'Quand le client revient : bouton Devis, « Charger », puis encaissez comme une vente.'
          ],
          image: { src: IMG + 'caisse-devis.webp', legende: 'Devis en cours, avec leur montant et leur date de validité.' }
        }
      ]
    },
    {
      id: 'resto-salle',
      titre: 'Prendre une commande en salle',
      resume: 'Le serveur ouvre la table, saisit les plats et les boissons, puis transmet la commande à la caisse.',
      profils: ['SERVEUR', 'CAISSIER', ...ENCADREMENT],
      variantes: RESTAURANT,
      rubriques: [
        {
          titre: 'Le plan de salle',
          etapes: [
            'Chaque salle a son onglet (Salle climatisée, Terrasse…) avec le nombre de tables libres.',
            'Couleur d\'une table : libre, occupée, articles à envoyer, prêt à servir. Elle affiche le nombre de personnes, le temps écoulé et le montant.',
            'À droite, les commandes au comptoir et à emporter.'
          ],
          image: { src: IMG + 'resto-salle.webp', legende: 'Plan de salle : T3 attend d\'être servie, T6 attend la validation de la caisse.' }
        },
        {
          titre: 'Ouvrir une table et saisir',
          etapes: [
            'Touchez une table libre, choisissez le nombre de personnes, puis « Prendre la commande ».',
            'Touchez « Ajouter » sur chaque plat ou boisson ; − et + corrigent la quantité.',
            'Si le plat a des options (cuisson, suppléments), touchez celles que le client demande : « Bien cuit », « Œuf + 200 F ». '
              + 'Le prix suit, et la cuisine lit le choix sur son bon.',
            '« + consigne » sous une ligne ajoute une précision pour la cuisine : « bien cuit », « sans glaçons »…',
            '« Transmettre à la caisse » : la caisse valide et envoie en cuisine et au bar.'
          ],
          image: { src: IMG + 'resto-saisie.webp', legende: 'Commande de la table P4 en cours de saisie, avec une consigne.' },
          conseils: ['« Changer de table » déplace la commande quand les clients changent de place.']
        },
        {
          titre: 'Un groupe sur plusieurs tables',
          etapes: [
            'Ouvrez une première table pour le groupe, puis touchez ✎ en haut de la commande.',
            '« Réunir une table » : choisissez une table libre. Le plan affiche « T1 + T2 », avec une seule commande et une seule addition.',
            'Pour rendre une table : ✎, puis « séparer ». À l\'encaissement, toutes les tables se libèrent.'
          ]
        },
        {
          titre: 'Les réservations',
          etapes: [
            'Bouton « Réservations » du plan de salle, puis « + Réserver une table » : nom, téléphone, date, heure, nombre de personnes et table.',
            'La table s\'affiche « Réservée » sur le plan deux heures avant, avec l\'heure et le nom. Elle reste utilisable en attendant.',
            'Le client arrive : touchez sa table, ou « Arrivé » dans la liste. Il ne vient pas : « Pas venu » libère la table.'
          ],
          conseils: ['Deux réservations de la même table doivent être espacées d\'au moins deux heures.']
        },
        {
          titre: 'Servir',
          texte: 'Quand la cuisine ou le bar a fini, la table passe à « prêt à servir ». Ouvrez-la et touchez « Servi ✓ » sur chaque ligne '
            + 'portée à table, ou « tout servir ». Une commande ne s\'encaisse qu\'une fois tout servi.',
          image: { src: IMG + 'resto-servir.webp', legende: 'Table T3 : les boissons sont prêtes, les plats encore en préparation.' }
        },
        {
          titre: 'Les appels des clients',
          texte: 'Avec les codes QR, le client peut appeler un serveur ou demander l\'addition depuis son téléphone. '
            + 'L\'appel s\'affiche sur la table : « J\'y vais » le prend en charge.'
        }
      ]
    },
    {
      id: 'resto-caisse',
      titre: 'Valider, envoyer en préparation et encaisser',
      resume: 'La caisse valide ce que le serveur ou le client a commandé, l\'envoie en cuisine et au bar, puis encaisse l\'addition.',
      profils: ['CAISSIER', ...ENCADREMENT],
      variantes: RESTAURANT,
      rubriques: [
        {
          titre: 'Valider une commande transmise',
          etapes: [
            'Une table « à valider » arrive du serveur ou du code QR de la table.',
            'Ouvrez-la : « Valider et envoyer » imprime les bons et les affiche sur les écrans de la cuisine et du bar.',
            '« Refuser » renvoie la demande, par exemple pour un plat épuisé.'
          ],
          image: { src: IMG + 'resto-valider.webp', legende: 'Commande transmise par le serveur pour la table T6, à valider par la caisse.' }
        },
        {
          titre: 'Encaisser l\'addition',
          etapes: [
            '« Addition » imprime l\'addition à présenter au client.',
            '« Encaisser » : toute l\'addition, ou « Par convive » pour que chacun paie ses articles.',
            'Choisissez le moyen de paiement, saisissez le montant reçu, puis « Valider ». La table se libère.'
          ],
          image: { src: IMG + 'resto-encaisser.webp', legende: 'Encaissement de la table P1 en espèces.' }
        },
        {
          titre: 'Au comptoir et à emporter',
          texte: 'Menu Caisse (écran Vente au comptoir) : tapez le nom du client, ajoutez les articles, choisissez « Sur place » ou '
            + '« Comptoir / à emporter », puis « Envoyer en préparation ». La commande s\'encaisse quand elle est prête, comme une table.',
          image: { src: IMG + 'resto-comptoir.webp', legende: 'Vente au comptoir : deux articles prêts à partir en préparation.' }
        }
      ]
    },
    {
      id: 'resto-cuisine',
      titre: 'L\'écran de préparation',
      resume: 'La cuisine et le bar voient arriver les bons à préparer, sans les prix, dans l\'ordre d\'arrivée.',
      profils: ['PREPARATEUR', ...ENCADREMENT],
      variantes: RESTAURANT,
      rubriques: [
        {
          titre: 'Faire avancer les bons',
          etapes: [
            'En haut, choisissez votre poste : Cuisine ou Bar. Seuls les produits de ses catégories s\'affichent.',
            'Trois colonnes : À préparer, En préparation, Prêts à servir. Chaque bon donne la table, le serveur, le nombre de personnes et les consignes.',
            '« Commencer » passe le bon en préparation ; « Prêt ! » prévient le serveur.',
            'La durée d\'attente de chaque bon s\'affiche : elle change de couleur quand elle s\'allonge.'
          ],
          image: { src: IMG + 'resto-cuisine.webp', legende: 'Écran de la cuisine : un bon à commencer, un bon en préparation.' },
          conseils: ['« Son actif » sonne à chaque nouveau bon ; « Plein écran » convient à une tablette fixée en cuisine.']
        }
      ]
    },
    {
      id: 'resto-installation',
      titre: 'Installer la salle, les postes et les codes QR',
      resume: 'Les salles et les tables, les postes de préparation et la commande par code QR se règlent une fois.',
      profils: [...ENCADREMENT],
      variantes: RESTAURANT,
      rubriques: [
        {
          titre: 'Salles et tables',
          etapes: [
            'Menu Caisse > Salle et tables : « + Salle », puis « + Table » (nom, places, forme). Une chaise est dessinée par place.',
            'Réglez sous le plan le délai d\'attente : au-delà, la table affiche « Attend 25 min » en rouge (0 pour ne jamais alerter).',
            'Faites glisser les tables pour reproduire votre salle ; touchez-en une pour la modifier.'
          ],
          image: { src: IMG + 'resto-plan.webp', legende: 'Plan de la salle climatisée, à dessiner en faisant glisser les tables.' }
        },
        {
          titre: 'Options des plats',
          etapes: [
            'Menu Stock > Options des plats, « + Nouveau groupe » : « Cuisson » (un seul choix) ou « Suppléments » (plusieurs choix, avec un prix).',
            'Cochez les catégories de plats concernées. Les options apparaissent à la prise de commande et sur la carte du code QR.'
          ],
          conseils: ['Changer un prix ne touche pas les commandes déjà prises.']
        },
        {
          titre: 'Postes de préparation et imprimantes',
          etapes: [
            'Caisse > Postes et imprimantes, « + Nouveau poste » : un nom (Cuisine, Bar), les catégories qu\'il reçoit et le personnel affecté.',
            '« + Imprimante » ajoute l\'imprimante réseau d\'un poste : chaque envoi y sort un bon sans prix.'
          ],
          image: { src: IMG + 'resto-ecrans.webp', legende: 'Deux postes : le bar pour les boissons, la cuisine pour le reste.' }
        },
        {
          titre: 'Commande par code QR',
          etapes: [
            'Caisse > Codes QR : cochez « Commande par code QR ».',
            'Choisissez si la caisse valide d\'abord (recommandé) ou si la commande part directement en cuisine.',
            '« Imprimer tous les codes », puis posez chaque code sur sa table. Le client y consulte la carte et commande depuis son téléphone.',
            'Hôtel : les codes des chambres s\'impriment au même endroit. Le client en séjour commande depuis sa chambre ; la commande arrive au nom « Ch. 12 - Client ».',
            'Le logo de l\'entreprise s\'affiche au milieu des codes : ajoutez-le dans les paramètres, puis réimprimez.'
          ],
          image: { src: IMG + 'resto-qr.webp', legende: 'Réglages de la commande par code QR et codes de la terrasse.' }
        }
      ]
    },
    {
      id: 'tableau-bord',
      titre: 'Suivre l\'activité',
      resume: 'Le tableau de bord résume la période : chiffre d\'affaires, coût des ventes, marge, dépenses et alertes de stock.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Lire le tableau de bord',
          etapes: [
            'Choisissez la période en haut à droite.',
            'Chiffre d\'affaires, coût d\'achat des produits vendus et marge brute ; puis dépenses et bénéfice net.',
            'Les alertes signalent les produits en rupture ou sous leur seuil, et les livraisons qui attendent.'
          ],
          image: { src: IMG + 'tableau-bord.webp', legende: 'Tableau de bord du point de vente sur le mois en cours.' },
          variantes: COMMERCE
        },
        {
          titre: 'Lire le tableau de bord',
          variantes: RESTAURANT,
          etapes: [
            'Choisissez la période en haut à droite.',
            'Chiffre d\'affaires, coût des ventes et marge brute ; puis dépenses et bénéfice net.',
            'L\'activité donne en direct les tables occupées et les articles en préparation.'
          ],
          image: { src: IMG + 'resto-tableau-bord.webp', legende: 'Tableau de bord du restaurant : ventes du mois et activité en salle.' }
        },
        {
          titre: 'Consulter et annuler une vente',
          texte: 'Menu Ventes : filtrez par caisse, période, client ou moyen de paiement. Seul le gérant ou l\'administrateur annule une vente, '
            + 'avec un motif ; le stock revient et l\'argent sort de la caisse.',
          image: { src: IMG + 'ventes.webp', legende: 'Liste des ventes avec ce qui reste dû sur les ventes à crédit.' }
        }
      ]
    },
    {
      id: 'caisses',
      titre: 'Ouvrir et fermer les caisses',
      resume: 'Le gérant ouvre chaque caisse avec un fond compté et la ferme en comptant le tiroir.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Ouvrir une caisse',
          etapes: [
            'Menu Caisse > Caisses. Une caisse est affectée à un ou plusieurs caissiers (« Modifier »).',
            '« Ouvrir » : comptez le fond de caisse billet par billet. Le caissier peut alors vendre.'
          ],
          image: { src: IMG + 'caisses.webp', legende: 'Les caisses, leur session ouverte et les caissiers affectés.' }
        },
        {
          titre: 'Fermer une caisse',
          etapes: [
            '« Fermer » sur la caisse : comptez les billets et les pièces du tiroir.',
            'À droite, Nova rapproche le comptage des espèces attendues (fond, ventes, entrées et sorties).',
            'Un écart demande une justification. « Fermer la caisse » clôt la session ; « Historique » la retrouve.'
          ],
          image: { src: IMG + 'fermer-session.webp', legende: 'Fermeture : 1 000 F manquent, la justification de l\'écart est demandée.' },
          conseils: ['Le mobile money n\'est pas dans le tiroir : il est rappelé à part pour contrôle.']
        }
      ]
    },
    {
      id: 'clients',
      titre: 'Clients, crédits et livraisons',
      resume: 'Chaque client a son compte : ce qu\'il doit, son argent déposé, ses versements et ce qui lui reste à livrer.',
      profils: [...ENCADREMENT],
      variantes: MATERIAUX,
      rubriques: [
        {
          titre: 'Le compte d\'un client',
          etapes: [
            'Menu Clients > Clients, « Compte » sur la ligne du client.',
            '« Encaisser un versement » règle ses ventes à crédit, des plus anciennes aux plus récentes.',
            '« Déposer de l\'argent » enregistre une avance qu\'il dépensera plus tard.'
          ],
          image: { src: IMG + 'compte-client.webp', legende: 'Compte de Batir Plus SARL : 150 000 F dus sur un plafond de 500 000 F.' }
        },
        {
          titre: 'Remettre la marchandise restante',
          texte: 'Clients > Reste à livrer liste les commandes payées dont le client n\'a pas tout emporté. « Remettre » sort du stock ce qu\'il '
            + 'prend aujourd\'hui et imprime le bon ; « Solder » rembourse ou annule ce qu\'il ne prendra pas.',
          image: { src: IMG + 'livraisons.webp', legende: 'Reste à livrer : 30 sacs de ciment payés, encore réservés au client.' }
        },
        {
          titre: 'Les devis',
          texte: 'Clients > Devis retrouve tous les devis, en cours ou expirés, avec leur client et leur montant.'
        }
      ]
    },
    {
      id: 'catalogue',
      titre: 'Gérer les produits',
      resume: 'Le catalogue fixe le prix, l\'unité, le suivi du stock et le seuil d\'alerte de chaque produit.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Ajouter un produit',
          etapes: [
            'Menu Stock > Produits, « + Nouvel article ».',
            'Nom, catégorie, prix de vente et coût d\'achat ; scannez le code-barres s\'il en a un.',
            '« Suivre le stock » pour un produit compté ; pas pour un service (livraison, pose).',
            'Seuil d\'alerte : sous ce niveau, le produit apparaît dans les alertes du tableau de bord.',
            'Ajoutez une photo : elle s\'affiche sur la tuile de la caisse.'
          ],
          image: { src: IMG + 'article.webp', legende: 'Fiche d\'un nouveau produit.' },
          conseils: [
            'Autres unités de vente : vendez le même produit au détail et en gros (sac et tonne), le stock restant compté dans l\'unité de base.',
            '« Importer » charge un catalogue entier depuis un fichier Excel.'
          ]
        },
        {
          titre: 'Catégories',
          texte: 'Stock > Catégories : chaque catégorie a une couleur et une icône, et devient un filtre de l\'écran de caisse. '
            + 'Masquez une catégorie pour la retirer de la caisse sans toucher à ses produits.',
          image: { src: IMG + 'articles.webp', legende: 'Les produits du catalogue avec leur catégorie, leur prix et leur stock.' },
          variantes: COMMERCE
        },
        {
          titre: 'Catégories',
          variantes: RESTAURANT,
          texte: 'Stock > Catégories : chaque catégorie (Plats, Grillades, Boissons…) a une couleur et une icône, et devient un filtre '
            + 'de la caisse et de la prise de commande. Un plat sans recette ne suit pas de stock ; les boissons, si.',
          image: { src: IMG + 'resto-articles.webp', legende: 'La carte du restaurant : plats sans suivi de stock, boissons comptées.' }
        },
        {
          titre: 'Recettes et ingrédients',
          variantes: RESTAURANT,
          etapes: [
            'Créez chaque ingrédient comme un article : « Usage : Ingrédient des recettes, jamais vendu », avec son unité (kg, litre, cl) '
              + 'et son coût d\'achat. Il n\'apparaît ni à la caisse ni sur la carte en ligne.',
            'Ouvrez le plat et, dans « Recette », ajoutez ses ingrédients et la quantité pour un plat : le coût et la marge s\'affichent aussitôt.',
            'À l\'envoi en cuisine, les ingrédients sortent du stock. Rechargez-le par vos commandes fournisseurs habituelles.',
            'Rapports > « Consommation des ingrédients » compare ce que les plats ont utilisé, les pertes et les écarts d\'inventaire.'
          ],
          conseils: [
            'Il manque un ingrédient en stock ? Le plat se vend quand même, et le gérant reçoit une alerte.',
            'Un plat annulé avant la préparation rend ses ingrédients ; ensuite, ils sont comptés en perte.',
            'Au bar, comptez la bouteille en cl (70 cl) : un verre de 4 cl sort 4 cl du stock.'
          ]
        }
      ]
    },
    {
      id: 'stock',
      titre: 'Approvisionner et compter le stock',
      resume: 'Le stock entre par les réceptions de commandes fournisseurs et se corrige par l\'inventaire.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Commander à un fournisseur',
          etapes: [
            'Menu Achats et dépenses > Réapprovisionnement, « + Nouvelle commande ».',
            'Choisissez le fournisseur, ajoutez les produits, leur quantité et leur coût unitaire (ou le total de la ligne : le coût unitaire se calcule), puis « Passer la commande ».',
            'À la livraison, ouvrez la commande puis « Réceptionner » : seules les quantités reçues entrent en stock ; une livraison partielle laisse le reste en attente.'
          ],
          image: { src: IMG + 'commande-fournisseur.webp', legende: 'Nouvelle commande de réapprovisionnement.' },
          conseils: [
            'Chaque réception forme un lot à son coût : les ventes puisent dans le lot le plus ancien, et la marge suit le vrai coût d\'achat.',
            'La réception crée la dette envers le fournisseur ; réglez-la depuis Achats et dépenses > Fournisseurs, bouton « Compte ».'
          ]
        },
        {
          titre: 'Faire l\'inventaire',
          etapes: [
            'Stock > Inventaire : comptez chaque produit en rayon et tapez la quantité trouvée (« ✓ Juste » si elle correspond).',
            '« Seulement les écarts » ne garde que les lignes à corriger.',
            '« Valider l\'inventaire » corrige le stock d\'un coup ; chaque écart reste tracé dans les mouvements de stock.'
          ],
          image: { src: IMG + 'inventaire.webp', legende: 'Inventaire : stock attendu et quantité comptée, produit par produit.' },
          variantes: COMMERCE
        },
        {
          titre: 'Faire l\'inventaire',
          variantes: RESTAURANT,
          etapes: [
            'Stock > Inventaire : comptez les boissons et produits suivis, et tapez la quantité trouvée (« ✓ Juste » si elle correspond).',
            '« Valider l\'inventaire » corrige le stock d\'un coup ; chaque écart reste tracé.'
          ],
          image: { src: IMG + 'resto-inventaire.webp', legende: 'Inventaire du restaurant : seules les boissons sont comptées.' }
        }
      ]
    },
    {
      id: 'depenses',
      titre: 'Enregistrer les dépenses',
      resume: 'Loyer, salaires, carburant : chaque dépense sort de la caisse, du coffre ou de la banque et réduit le bénéfice.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Saisir une dépense',
          etapes: [
            'Menu Achats et dépenses > Dépenses, « + Nouvelle dépense ».',
            'Catégorie, libellé, montant et bénéficiaire.',
            'Payé par : la caisse (choisissez la session ouverte d\'où sortent les espèces) ou la banque.',
            'Joignez le justificatif : facture, reçu ou bulletin de paie.'
          ],
          image: { src: IMG + 'depense.webp', legende: 'Nouvelle dépense payée par la caisse.' },
          conseils: [
            'Charges récurrentes (loyer, internet) : enregistrez-les une fois dans l\'onglet « Dépenses récurrentes », puis réglez-les chaque mois en un clic.',
            'Avec l\'option « Validation des dépenses de caisse », une dépense de caisse attend la validation du gérant puis de l\'administrateur.'
          ]
        }
      ]
    },
    {
      id: 'rapports',
      titre: 'Rapports',
      resume: 'Ventes, stock, achats et dépenses : chaque rapport s\'affiche et s\'exporte en Excel, PDF ou CSV.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Sortir un rapport',
          etapes: [
            'Menu Rapports : choisissez le rapport à gauche (commandes encaissées, ventes par produit, par vendeur, état du stock, dettes fournisseurs…).',
            'Choisissez la période, filtrez les lignes si besoin.',
            '« Exporter » : Excel, PDF ou CSV.'
          ],
          image: { src: IMG + 'rapports.webp', legende: 'Rapport des commandes encaissées sur le mois.' }
        },
        {
          titre: 'Ventes hors ligne',
          texte: 'Quand le réseau tombe, la caisse continue en espèces : les ventes restent sur l\'appareil et partent au retour du réseau. '
            + 'Ventes > Ventes hors ligne montre celles qui attendent ou dont le stock manquait, à régulariser par le gérant.'
        }
      ]
    },
    {
      id: 'produits-finances',
      titre: 'Les produits financés par les associés',
      resume: 'Un compte par groupe de produits que des associés financent : leurs apports, le coût des ventes qui revient au compte, '
        + 'les achats et ce qui revient à chacun.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Créer un compte',
          etapes: [
            'Trésorerie > Produits financés, « + Nouveau compte ». Le formulaire tient en trois étapes.',
            '1. Les produits financés : une catégorie entière ou des produits un par un. Le stock déjà en magasin et sa valeur au coût s\'affichent.',
            '2. Les financeurs : l\'associé et son taux de financement ; la barre montre la part des associés et celle de l\'entreprise. '
              + 'Cochez si chacun touche aussi sa part de marge, et si cette part diffère du taux.',
            '3. Le stock déjà en magasin : décoché par défaut, le compte démarre à découvert jusqu\'aux premiers apports. '
              + 'Cochez « Il est apporté par les financeurs » pour le répartir selon les taux.',
            '« Créer le compte ».'
          ],
          conseils: ['Un produit n\'appartient qu\'à un seul compte ; une ligne de produit l\'emporte sur sa catégorie.']
        },
        {
          titre: 'Suivre un compte',
          etapes: [
            '« Voir » sur la ligne du compte : ses chiffres (apports, coût des ventes revenu, achats, solde, stock, capital), ses financeurs '
              + 'et les demandes de retrait.',
            '« Produits du compte » ajoute ou retire des produits ; « + Ajouter de l\'argent » enregistre un apport.',
            '« Détail du compte » ouvre une page à part : les produits du compte, ceux qui en sont sortis, et le relevé de toutes les '
              + 'opérations. L\'administrateur y annule un apport saisi par erreur.'
          ]
        },
        {
          titre: 'Retraits et départs',
          texte: 'Sur la ligne d\'un financeur, « Retrait » ou « Départ » enregistre la demande ; l\'administrateur la valide avec le versement '
            + '(banque ou coffre). « Ce qui lui revient » est la limite de ses retraits, et ce qu\'on lui verse s\'il quitte le compte.'
        }
      ]
    },
    {
      id: 'espace-associe',
      titre: 'L\'espace de l\'associé',
      resume: 'L\'associé suit sa part des bénéfices, les versements reçus, le fonds de réserve et les produits qu\'il finance.',
      profils: ['ASSOCIE'],
      rubriques: [
        {
          titre: 'Se repérer',
          etapes: [
            'Tableau de bord : sa part de marge du mois et son évolution.',
            'Mon compte > Mon compte : deux onglets, « Mes versements » et « Mes produits financés ».',
            'Mon compte > Fonds de réserve : le solde du fonds, les dépenses communes qu\'il a payées et ses propres apports.'
          ]
        },
        {
          titre: 'Mes versements',
          etapes: [
            'Les chiffres du haut : solde du sous-compte, reste à verser, reçu au total, estimation du mois en cours.',
            'À gauche, les versements à valider : vérifiez le bordereau, puis « Valider la réception » ou « Refuser » avec le motif.',
            'À droite, l\'historique du sous-compte : versements reçus et apports au fonds.',
            '« Apporter au fonds de réserve » verse une partie du solde au fonds commun.'
          ],
          conseils: ['Le nombre de versements à valider s\'affiche sur l\'onglet.']
        },
        {
          titre: 'Mes produits financés',
          etapes: [
            'Choisissez la période. Les chiffres du haut : son avoir, ce qu\'il a apporté et ce qu\'il peut retirer aujourd\'hui.',
            'Pour chaque compte : solde, stock au coût, capital, son avoir et l\'écart avec son taux.',
            '« Détail du compte » : les ventes, le coût d\'achat et la marge de chaque produit sur la période, les produits du compte et le relevé.',
            '« Demander un retrait » ou « Demander mon départ » : l\'administrateur valide et verse.'
          ]
        }
      ]
    },
    {
      id: 'reglages',
      titre: 'Réglages et options',
      resume: 'Réservé à l\'administrateur : les options s\'activent une à une ; désactivées, elles ne changent rien.',
      profils: ['ADMIN'],
      rubriques: [
        {
          titre: 'Les options',
          etapes: [
            'Bénéfices des associés : chaque associé touche une part de la marge des produits auxquels il est rattaché.',
            'Circuit des espèces : les recettes remontent du caissier au coffre du gérant puis au compte de l\'entreprise. '
              + 'Après la fermeture d\'une caisse, validez sa recette dans « Remises et coffre ».',
            'Validation des dépenses de caisse : gérant puis administrateur, avant que l\'argent sorte.',
            'Fonds de réserve : un fonds commun alimenté par des apports, qui paie les dépenses communes.',
            'Verrouillage de la caisse : délai sans geste avant que l\'écran du caissier se verrouille.'
          ],
          image: { src: IMG + 'reglages.webp', legende: 'Réglages du point de vente : les options et leurs explications.' }
        },
        {
          titre: 'Commerce général',
          variantes: MATERIAUX,
          texte: 'La partie Commerce général règle la vente à crédit (plafond, délai, acompte minimum, crédit permis au caissier), les devis '
            + 'et leur validité, la facture A4 et la TVA, les unités de vente, la livraison en plusieurs fois et le délai d\'échange.'
        },
        {
          titre: 'Le personnel',
          texte: 'Administration > Utilisateurs crée les comptes : Gérant, Caissier, et selon les options Associé ou Magasinier. '
            + 'Un caissier n\'ouvre que l\'écran de caisse ; il crée son code PIN à sa première connexion.'
        }
      ]
    }
  ]
};
