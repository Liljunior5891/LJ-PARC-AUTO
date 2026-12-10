import { GuideModule } from './types';

const IMG = '/aide/agences/';
const TOUS = ['ADMIN', 'SUPERVISEUR_AGENCE', 'CAISSIER_AGENCE'] as const;
const ENCADREMENT = ['ADMIN', 'SUPERVISEUR_AGENCE'] as const;

/** Guide du module Agences multiservices (mobile money, transferts, cartes prépayées). */
export const GUIDE_AGENCES: GuideModule = {
  module: 'AGENCES',
  titre: 'Agences multiservices',
  intro: 'Le module Agences suit l\'activité d\'une ou plusieurs agences de services financiers : dépôts et retraits '
    + 'mobile money, transferts d\'argent, cartes prépayées. Chaque opération met à jour la caisse et le float de l\'opérateur, '
    + 'calcule la commission de l\'agence et reste tracée. Ce guide suit une journée type, de la connexion à la clôture.',
  chapitres: [
    {
      id: 'connexion',
      titre: 'Se connecter et déverrouiller sa caisse',
      resume: 'Votre adresse e-mail et votre mot de passe ouvrent votre session ; le caissier protège en plus son écran par un code PIN.',
      profils: [...TOUS],
      rubriques: [
        {
          titre: 'Première connexion',
          etapes: [
            'Ouvrez Nova et saisissez l\'adresse e-mail et le mot de passe provisoire donnés par votre administrateur.',
            'La fenêtre « Mon compte » s\'ouvre : choisissez votre propre mot de passe. Il remplace le mot de passe provisoire.',
            'Un caissier crée ensuite son code PIN de 4 à 6 chiffres, qu\'il est seul à connaître.'
          ],
          conseils: [
            'Votre nom et vos profils s\'affichent en haut à droite. Un clic sur l\'avatar ouvre « Mon compte », ce guide et la déconnexion.'
          ]
        },
        {
          titre: 'L\'écran verrouillé du caissier',
          texte: 'Après quelques minutes sans activité, ou d\'un clic sur le cadenas 🔒, l\'écran du caissier se verrouille. '
            + 'Personne ne peut saisir d\'opération à sa place pendant qu\'il s\'absente du guichet.',
          etapes: [
            'Tapez votre code PIN sur le pavé, puis appuyez sur ✓.',
            'Si un collègue prend le poste, il choisit « Changer d\'utilisateur » et se connecte avec son propre compte.'
          ],
          image: { src: IMG + 'verrou.webp', legende: 'Écran verrouillé : le code PIN du caissier rouvre sa session.' },
          conseils: ['Le délai de verrouillage se règle par l\'administrateur dans Réglages > Réglage des droits.'],
        }
      ]
    },
    {
      id: 'tableau-bord',
      titre: 'Lire le tableau de bord',
      resume: 'La première page résume l\'activité sur la période choisie : trésorerie, chiffre d\'affaires, résultat et alertes.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Les indicateurs',
          etapes: [
            'Choisissez la période en haut à droite (aujourd\'hui, cette semaine, ce mois…) et, si besoin, un service ou un caissier.',
            'Trésorerie disponible : tout l\'argent de l\'agence en ce moment, espèces, floats et banque.',
            'Chiffre d\'affaires : les commissions gagnées et la marge des cartes vendues. L\'argent des clients qui transite n\'en fait pas partie.',
            'Résultat net : le chiffre d\'affaires moins le coût des cartes, les dépenses et les frais financiers.',
            'Plus bas : répartition cash / virtuel, alertes (float bas, échéance proche, clôture en retard) et commissions par service.'
          ],
          image: { src: IMG + 'tableau-bord.webp', legende: 'Tableau de bord de l\'agence sur le mois en cours.' }
        }
      ]
    },
    {
      id: 'tableau-bord-caissier',
      titre: 'Mon tableau de bord',
      resume: 'Le caissier voit sa caisse, ses opérations, ses commissions et sa petite caisse de dépenses.',
      profils: ['CAISSIER_AGENCE'],
      rubriques: [
        {
          titre: 'Ma caisse en un coup d\'œil',
          etapes: [
            'Le bandeau « Ma caisse » donne le numéro de votre session, l\'heure d\'ouverture et le montant attendu dans votre tiroir.',
            'Les cartes en dessous résument votre période : espèces en caisse, chiffre d\'affaires, petite caisse, nombre d\'opérations.',
            'Le bouton « Fermer ma caisse » lance le comptage de fin de service (voir plus loin).'
          ],
          image: { src: IMG + 'caissier-tableau-bord.webp', legende: 'Tableau de bord du caissier : sa caisse et son activité.' },
          conseils: ['Sans caisse ouverte, vos opérations passent par la caisse générale de l\'agence : demandez à votre superviseur d\'ouvrir la vôtre.']
        }
      ]
    },
    {
      id: 'transaction',
      titre: 'Saisir une transaction',
      resume: 'Dépôt, retrait, envoi ou paiement de transfert : quatre étapes, et un résumé qui montre l\'effet avant de valider.',
      profils: [...TOUS],
      rubriques: [
        {
          titre: 'Les quatre étapes',
          etapes: [
            'Menu Transactions, bouton « + Nouvelle transaction ».',
            '1. Service : touchez le logo de l\'opérateur (Mixx by Yas, Moov Money, Xpress Cash…).',
            '2. Opération : Dépôt, Retrait, Envoi ou Paiement de transfert. Pour un transfert, choisissez aussi le réseau (Western Union, MoneyGram…).',
            '3. Montant : tapez-le ou touchez un montant rapide. Les milliers se séparent tout seuls : « 1 500 000 ».',
            '4. Client : le téléphone est obligatoire ; le nom, la référence de l\'opérateur et la pièce d\'identité complètent la fiche.',
            'Vérifiez le résumé à droite, puis « Valider ». « Valider et continuer » garde la fenêtre ouverte pour le client suivant.'
          ],
          image: { src: IMG + 'transaction.webp', legende: 'Nouvelle transaction : un retrait Mixx de 50 000 F, sa commission et son effet sur la caisse et le float.' }
        },
        {
          titre: 'Ce que dit le résumé',
          texte: 'Le résumé calcule la commission selon le barème en vigueur et montre comment bougent la caisse et le float '
            + 'de l\'opérateur. Un dépôt fait entrer des espèces et sortir du float ; un retrait fait l\'inverse.',
          conseils: [
            'Float ou caisse insuffisant : le résumé l\'affiche en rouge et la validation est bloquée. Demandez un approvisionnement.',
            'Champ oublié : en cliquant sur Valider, Nova liste les champs à remplir, par exemple « Téléphone ».',
            'Même opération, même montant et même téléphone il y a moins de deux minutes : Nova signale un doublon possible. Cochez « je confirme » seulement si c\'est bien une nouvelle opération.',
            'Commission modifiée à la main : un motif est demandé, et le changement est noté au journal d\'audit.'
          ]
        },
        {
          titre: 'Sans connexion internet',
          texte: 'Si le réseau tombe, le bouton devient « Garder hors ligne » : la transaction reste sur l\'appareil et part toute seule '
            + 'au retour du réseau. Une opération refusée à l\'envoi (float épuisé entre-temps, caisse fermée) arrive dans '
            + 'Agence > Opérations hors ligne, où le superviseur la reprend ou l\'abandonne.'
        }
      ]
    },
    {
      id: 'historique',
      titre: 'Retrouver et annuler une transaction',
      resume: 'L\'historique filtre par période, service, statut, montant ou client ; une erreur se corrige par une annulation motivée.',
      profils: [...TOUS],
      rubriques: [
        {
          titre: 'Chercher',
          etapes: [
            'Menu Transactions : choisissez la période, puis filtrez par service, statut ou montant.',
            'La zone de recherche accepte une référence (TX-…), la référence de l\'opérateur, un téléphone ou un nom de client.',
            'Le caissier ne voit que ses propres opérations ; le superviseur et l\'administrateur voient toute l\'agence.'
          ],
          image: { src: IMG + 'transactions.webp', legende: 'Historique des transactions avec ses totaux : nombre, volume, commissions.' }
        },
        {
          titre: 'Annuler',
          texte: 'Une transaction validée ne se modifie pas. Ouvrez-la, puis « Annuler la transaction » avec un motif : Nova passe '
            + 'l\'écriture inverse et les soldes reviennent à leur état d\'avant.',
          conseils: [
            'L\'annulation dépend des droits du profil (Réglages > Réglage des droits). Par défaut, seuls le superviseur et l\'administrateur annulent.',
            'Une journée clôturée et validée ne s\'annule plus : il faut d\'abord la rouvrir.'
          ]
        }
      ]
    },
    {
      id: 'caisses',
      titre: 'Ouvrir et fermer les caisses des caissiers',
      resume: 'Chaque caissier travaille sur sa propre caisse, ouverte avec un fond et fermée par un comptage que le superviseur valide.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Ouvrir une caisse',
          etapes: [
            'Menu Agence > Caisses des caissiers.',
            'Sur la carte du caissier, « Ouvrir la caisse ».',
            'Comptez les billets et pièces remis comme fond : le total se calcule au fur et à mesure.',
            '« Ouvrir avec … F » : le fond sort de la caisse générale et entre dans la caisse du caissier.'
          ],
          image: { src: IMG + 'caisses.webp', legende: 'Caisses des caissiers : une caisse ouverte, une caisse soumise à valider, un caissier sans caisse.' }
        },
        {
          titre: 'Valider ou rejeter un comptage',
          texte: 'Quand un caissier ferme sa caisse, sa carte passe à « Comptage soumis ». Comparez son comptage au tiroir reçu.',
          etapes: [
            '« Valider » : l\'argent revient à la caisse générale. Un écart éventuel est noté avec la justification du caissier.',
            '« Rejeter » avec un motif : la caisse est rouverte et le caissier recompte.'
          ],
          image: { src: IMG + 'caisse-valider.webp', legende: 'Validation du comptage d\'une caissière : billettage, montant attendu et écart.' }
        }
      ]
    },
    {
      id: 'fermer-caisse',
      titre: 'Fermer ma caisse en fin de service',
      resume: 'Le caissier compte son tiroir, justifie un écart s\'il y en a un, et remet sa caisse au superviseur.',
      profils: ['CAISSIER_AGENCE'],
      rubriques: [
        {
          titre: 'Compter son tiroir',
          etapes: [
            'Bouton « 🔒 Fermer ma caisse » sur le tableau de bord ou l\'écran Transactions.',
            'Saisissez le nombre de billets et de pièces de chaque valeur.',
            'Nova compare le total au montant attendu : « la caisse est juste », « il manque de l\'argent » ou « il y a trop d\'argent ».',
            'En cas d\'écart, la justification est obligatoire (par exemple « erreur de monnaie rendue »).',
            'Envoyez : votre caisse est bloquée jusqu\'à la validation du superviseur, qui reçoit le tiroir.'
          ],
          image: { src: IMG + 'fermer-caisse.webp', legende: 'Fermeture de caisse : le comptage dépasse le montant attendu, la justification de l\'écart est demandée.' },
          conseils: ['Si le superviseur rejette votre comptage, sa raison s\'affiche sur votre caisse : recomptez et renvoyez.']
        }
      ]
    },
    {
      id: 'mouvements',
      titre: 'Approvisionner les floats et déplacer de l\'argent',
      resume: 'Les mouvements entre comptes (achat de float, versement à la banque, transfert interne) ne sont ni des recettes ni des dépenses.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Enregistrer un mouvement',
          etapes: [
            'Menu Finance > Mouvements, « + Nouveau mouvement ».',
            'Choisissez le type : approvisionnement de float, versement ou retrait bancaire, transfert interne, crédit de commission, régularisation.',
            'Indiquez le compte débité, le compte crédité, le montant et le motif. Joignez la pièce si vous l\'avez (reçu de l\'opérateur, bordereau).',
            '« Enregistrer » : les soldes bougent tout de suite.'
          ],
          image: { src: IMG + 'mouvement.webp', legende: 'Nouveau mouvement : achat de float Moov Money payé par la caisse générale.' },
          conseils: [
            'Au-delà du seuil réglé (500 000 F par défaut), le mouvement saisi par un superviseur attend la validation d\'une autre personne habilitée : '
            + 'les soldes ne bougent qu\'après. Retrouvez-le dans l\'onglet « En attente ».',
            'Une régularisation corrige le solde d\'un seul compte. Elle est toujours validée par un tiers.'
          ]
        },
        {
          titre: 'Valider un mouvement en attente',
          texte: 'Onglet « En attente » : « Valider » applique le mouvement, « Rejeter » l\'écarte avec un motif. Un superviseur ne valide pas son propre mouvement ; l\'administrateur le peut.',
          image: { src: IMG + 'mouvements.webp', legende: 'Liste des mouvements : un approvisionnement de 600 000 F attend sa validation.' }
        }
      ]
    },
    {
      id: 'soldes',
      titre: 'Suivre les soldes et la trésorerie',
      resume: 'Chaque solde se calcule à partir du registre des écritures : il ne se saisit pas et ne se modifie pas à la main.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Lire les soldes',
          etapes: [
            'Menu Finance > Soldes et trésorerie.',
            'Les comptes sont groupés en cash (caisse générale, caisses des caissiers, petites caisses), virtuel (un float par service) et banque.',
            'Pour chaque compte : solde d\'ouverture, entrées, sorties et solde actuel. « Registre » détaille chaque écriture.'
          ],
          image: { src: IMG + 'soldes.webp', legende: 'Soldes et trésorerie de l\'agence, compte par compte.' }
        },
        {
          titre: 'Ajouter un compte',
          texte: 'L\'administrateur ajoute un compte bancaire (« + Compte bancaire ») ou une petite caisse de dépenses affectée à un caissier '
            + '(« + Petite caisse »). On alimente ensuite la petite caisse par un transfert interne, avec le lien « Alimenter ».',
          conseils: ['À la mise en service, « Soldes de départ » enregistre l\'argent déjà présent dans chaque compte.']
        }
      ]
    },
    {
      id: 'depenses',
      titre: 'Enregistrer une dépense',
      resume: 'Loyer, électricité, transport : chaque dépense sort d\'un compte de l\'agence et compte comme charge dans le résultat.',
      profils: [...TOUS],
      rubriques: [
        {
          titre: 'Saisir une dépense',
          etapes: [
            'Menu Dépenses, « + Nouvelle dépense ».',
            'Choisissez la catégorie, tapez le montant et le libellé ; précisez le bénéficiaire et la référence de la facture.',
            'Le caissier paie depuis sa petite caisse ; l\'administrateur choisit le compte payeur (caisse générale, banque…).',
            'Joignez la photo du reçu : la dépense apparaît sinon dans « Sans justificatif ».'
          ],
          image: { src: IMG + 'depense.webp', legende: 'Nouvelle dépense : si un champ manque, Nova le dit avant d\'enregistrer.' },
          conseils: [
            'Le caissier dépense dans la limite du plafond réglé et de sa petite caisse. Sans petite caisse, il demande à l\'administrateur d\'en ouvrir une.',
            'Si la validation des dépenses de caisse est activée, rien n\'est débité avant le visa du superviseur puis l\'approbation de l\'administrateur (onglet « À valider »).'
          ]
        },
        {
          titre: 'Charges récurrentes et suivi',
          texte: 'L\'onglet « Charges récurrentes » enregistre une fois le loyer ou l\'abonnement internet ; chaque mois, un clic règle toutes '
            + 'les charges dues sans doublon. « Suivi mensuel » compare les dépenses mois par mois.',
          image: { src: IMG + 'depenses.webp', legende: 'Liste des dépenses du mois et leurs totaux par catégorie.' }
        }
      ]
    },
    {
      id: 'cartes',
      titre: 'Vendre et recharger des cartes prépayées',
      resume: 'Les cartes entrent en stock à leur coût d\'achat ; chaque vente dégage une marge, chaque recharge une commission.',
      profils: [...TOUS],
      rubriques: [
        {
          titre: 'Vendre une carte',
          etapes: [
            'Menu Cartes prépayées, « 💳 Vendre une carte ».',
            'Choisissez le produit, puis saisissez le numéro de chaque carte vendue (Entrée l\'ajoute à la liste).',
            'Le téléphone du client est obligatoire. Validez : le prix est encaissé et la carte sort du stock.'
          ],
          image: { src: IMG + 'cartes.webp', legende: 'Cartes prépayées : stock disponible, ventes et recharges de la période.' }
        },
        {
          titre: 'Recharger une carte',
          texte: '« ⚡ Recharger une carte » : montant, numéro de la carte (Nova n\'en garde que les 4 derniers chiffres) et téléphone du client. '
            + 'Seule la commission est un revenu pour l\'agence.'
        },
        {
          titre: 'Entrer des cartes en stock',
          texte: 'Réservé au superviseur et à l\'administrateur : « 📦 Entrée en stock », avec la quantité, le coût unitaire, le fournisseur '
            + 'et le compte qui paie. Chaque entrée forme un lot ; les ventes puisent dans le lot le plus ancien.'
        }
      ]
    },
    {
      id: 'credits',
      titre: 'Crédits, dettes et avances',
      resume: 'Ce que l\'agence doit et ce qu\'on lui doit, avec leurs échéances et leurs remboursements.',
      profils: ['ADMIN'],
      rubriques: [
        {
          titre: 'Enregistrer un crédit ou une avance',
          etapes: [
            'Menu Finance > Crédits et dettes, « + Nouveau crédit ou dette ».',
            'Choisissez la nature : crédit reçu, apport de fonds, avance accordée (à un employé par exemple) ou dette.',
            'Indiquez le tiers, l\'objet, le montant et le compte où l\'argent entre ou d\'où il sort.',
            'Ajoutez les échéances prévues : Nova prévient quelques jours avant chacune.'
          ],
          image: { src: IMG + 'credits.webp', legende: 'Une avance sur salaire de 30 000 F à récupérer en deux échéances.' },
          conseils: ['L\'argent emprunté n\'est pas un revenu et le capital remboursé n\'est pas une charge : seuls les intérêts et frais entrent dans le résultat.']
        },
        {
          titre: 'Enregistrer un remboursement',
          texte: 'Sur la ligne du crédit, « Encaisser » ou « Enregistrer un remboursement » : capital, intérêts éventuels et compte concerné. '
            + 'La barre de progression montre ce qui reste dû.'
        }
      ]
    },
    {
      id: 'fonds',
      titre: 'Fonds et capitaux',
      resume: 'Le fonds de roulement alloué à chaque produit et les apports des associés ou du propriétaire.',
      profils: ['ADMIN'],
      rubriques: [
        {
          titre: 'Enregistrer un apport',
          etapes: [
            'Menu Finance > Fonds et capitaux. « Apporteurs » liste les personnes qui apportent des fonds.',
            '« + Nouvel apport » : l\'apporteur (ou un bénéfice réinvesti), le montant et le compte qui le reçoit.',
            'Onglet « Fonds de roulement » : fixez la somme à garder sur chaque float et dans les espèces. Nova montre ce qui manque.'
          ],
          image: { src: IMG + 'fonds.webp', legende: 'Fonds de roulement par produit et apports enregistrés.' }
        }
      ]
    },
    {
      id: 'rapprochement',
      titre: 'Rapprocher les commissions des opérateurs',
      resume: 'Pour les services qui versent la commission plus tard, cochez les opérations couvertes par chaque versement reçu.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Enregistrer un versement',
          etapes: [
            'Menu Finance > Rapprochement : chaque service à commission différée montre ce que l\'opérateur doit encore. '
              + 'Les services en « crédit immédiat » n\'ont rien à rapprocher.',
            'Ouvrez le service, cochez les commissions couvertes, puis « Versement pour la sélection » (ou pour toute la période).',
            'Saisissez le montant réellement versé et le compte qui le reçoit : l\'écart entre attendu et versé est calculé.'
          ],
          image: { src: IMG + 'rapprochement.webp', legende: 'Rapprochement : commissions attendues par service.' }
        }
      ]
    },
    {
      id: 'cloture',
      titre: 'Clôturer la journée',
      resume: 'Comptez le cash, relevez le solde de chaque float chez l\'opérateur, justifiez les écarts : la journée validée est verrouillée.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Préparer et soumettre la clôture',
          etapes: [
            'Menu Agence > Clôture de caisse, choisissez la journée.',
            'Fermez d\'abord toutes les caisses des caissiers : Nova le rappelle en rouge tant qu\'il en reste une ouverte.',
            'Pour chaque compte, saisissez le solde réel (« = juste » recopie le solde théorique). Justifiez chaque écart.',
            '« Soumettre la clôture ».'
          ],
          image: { src: IMG + 'cloture.webp', legende: 'Clôture de la journée : solde théorique, solde réel et écart pour chaque compte.' }
        },
        {
          titre: 'Valider ou rouvrir',
          texte: 'Une autre personne habilitée valide la clôture (« Valider et verrouiller la journée ») ou la rejette avec un motif ; l\'administrateur peut valider la sienne. '
            + 'Une journée validée n\'accepte plus aucune saisie. Pour corriger, « Rouvrir la journée » avec un motif.'
        }
      ]
    },
    {
      id: 'rapports',
      titre: 'Rapports et journal d\'audit',
      resume: 'Chaque rapport s\'affiche à l\'écran et s\'exporte à l\'identique en Excel, PDF ou CSV.',
      profils: [...ENCADREMENT],
      rubriques: [
        {
          titre: 'Sortir un rapport',
          etapes: [
            'Menu Rapports : choisissez le rapport à gauche (synthèse, transactions, commissions, dépenses, mouvements, écarts de caisse…).',
            'Choisissez la période et, si besoin, l\'agence.',
            'Exportez avec « Excel », « PDF » ou « CSV » : l\'agence, la période et la date de génération figurent sur le document.'
          ],
          image: { src: IMG + 'rapports.webp', legende: 'Synthèse du mois, jour par jour, prête à exporter.' }
        },
        {
          titre: 'Le journal d\'audit',
          texte: 'Administrateur : Administration > Journal d\'audit, bouton « Journal des agences ». Chaque action sensible y est notée et ne peut être ni modifiée ni effacée. '
            + 'Ouvertures de caisse, annulations, commissions modifiées, barèmes, mouvements, clôtures : qui, quand, quoi.',
          image: { src: IMG + 'audit.webp', legende: 'Journal d\'audit : chaque action sensible avec son auteur et sa date.' }
        }
      ]
    },
    {
      id: 'mise-en-route',
      titre: 'Mettre en route une agence',
      resume: 'Réservé à l\'administrateur : agence et personnel, services, barèmes de commission, réglages et droits.',
      profils: ['ADMIN'],
      rubriques: [
        {
          titre: 'L\'agence et son personnel',
          etapes: [
            'Créez d\'abord les comptes du superviseur et des caissiers dans Administration > Utilisateurs, avec le profil « Superviseur d\'agence » ou « Caissier d\'agence ».',
            'Menu Agence > Agences : « Modifier » l\'agence créée à l\'activation du module (nom, adresse, téléphone, responsable).',
            'Cochez le personnel rattaché : un superviseur et un caissier ne voient que les agences où ils sont rattachés.'
          ],
          image: { src: IMG + 'agences.webp', legende: 'L\'agence, son responsable et son personnel.' },
          conseils: ['Le nombre d\'agences dépend de votre abonnement. Pour en ouvrir d\'autres, demandez l\'option « plusieurs agences ».']
        },
        {
          titre: 'Services et opérations',
          texte: 'Réglages > Services et commissions liste les opérateurs proposés au guichet et, pour chaque opération, son effet sur le cash '
            + 'et sur le float. Un service se désactive sans perdre son historique ; un réseau de transfert (Western Union, Ria…) s\'ajoute au service qui le porte.',
          image: { src: IMG + 'services.webp', legende: 'Services et opérations : la règle de chaque opération sur le cash et le virtuel.' }
        },
        {
          titre: 'Barèmes de commission',
          etapes: [
            'Réglages > Barèmes de commission, choisissez un service à gauche.',
            '« + Barème pour … » : l\'opération (et le réseau), puis le mode : montant fixe, pourcentage ou tranches de montant.',
            'Le testeur à droite donne la commission d\'un montant d\'essai.',
            'Pour changer un barème, créez sa nouvelle version avec une date d\'effet : l\'ancienne reste dans l\'historique, et une opération déjà validée garde sa commission.'
          ],
          image: { src: IMG + 'baremes.webp', legende: 'Barème par tranches du retrait Mixx by Yas et son testeur.' },
          conseils: ['Les barèmes d\'exemple chargés à l\'activation reproduisent le cahier des charges : remplacez-les par les grilles réelles de vos opérateurs.']
        },
        {
          titre: 'Réglages et droits',
          texte: 'Réglages > Réglage des droits fixe les règles communes : heure de bascule de la journée, délai de détection des doublons, '
            + 'montant maximum par transaction, seuil de validation des mouvements, plafond de dépense du caissier, validation des dépenses de caisse, '
            + 'délai de verrouillage et comptage par billettage. Le tableau des droits dit, profil par profil, qui annule, qui valide et qui voit quoi. '
            + 'Par défaut, les crédits, les fonds et les rapports financiers complets sont réservés à l\'administrateur : cochez-les pour le superviseur s\'il doit y accéder.',
          image: { src: IMG + 'reglages.webp', legende: 'Réglages communs aux agences et droits par profil.' }
        }
      ]
    }
  ]
};
