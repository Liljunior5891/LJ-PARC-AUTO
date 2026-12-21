import { GuideModule } from './types';

const IMG = '/aide/parc/';
const GESTION = ['ADMIN', 'GESTIONNAIRE_PARC'] as const;

/** Guide de la Gestion de parc : véhicules, chauffeurs, recettes, dépenses, maintenance et facturation. */
export const GUIDE_PARC: GuideModule = {
  module: 'GESTION_PARC',
  titre: 'Gestion de parc',
  intro: 'La Gestion de parc suit chaque véhicule de l\'entreprise : qui le conduit, ce qu\'il rapporte, ce qu\'il coûte, ses papiers '
    + 'et son entretien. Toute recette et presque toute dépense se rattachent à un véhicule : c\'est ce qui permet de calculer '
    + 'la rentabilité de chacun.',
  chapitres: [
    {
      id: 'pilotage',
      titre: 'Piloter le parc',
      resume: 'Trois écrans de synthèse : le tableau de bord, la direction et la rentabilité par véhicule.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Le tableau de bord',
          etapes: [
            'Choisissez la période en haut à droite.',
            'Chiffre d\'affaires, dépenses et résultat de la période.',
            'État du parc : véhicules disponibles, en mission, en location, à l\'atelier, et ceux sans chauffeur.',
            'Alertes documentaires : papiers expirés ou à renouveler sous 30 jours, permis des chauffeurs.'
          ],
          image: { src: IMG + 'tableau-bord.webp', legende: 'Tableau de bord du parc sur le mois en cours.' }
        },
        {
          titre: 'Direction : ce qui va, ce qui coince',
          texte: 'Accueil > Direction résume la période en une phrase (« le parc est rentable, mais deux véhicules sont en perte »), '
            + 'puis liste ce qui va bien et ce qui demande une décision. Chaque point mène à l\'écran où agir.',
          image: { src: IMG + 'direction.webp', legende: 'Pilotage : résultat de la période et points qui demandent une décision.' }
        },
        {
          titre: 'Rentabilité par véhicule',
          texte: 'Accueil > Rentabilité compare les véhicules sur la même échelle : recettes en vert, dépenses en rouge, résultat, '
            + 'coût et revenu au kilomètre. « Performance » ouvre le détail d\'un véhicule.',
          image: { src: IMG + 'rentabilite.webp', legende: 'Rentabilité : le plus rentable, le moins rentable, le plus coûteux.' }
        }
      ]
    },
    {
      id: 'vehicules',
      titre: 'Les véhicules',
      resume: 'Chaque véhicule a sa fiche : identification, caractéristiques, achat, kilométrage, recettes, dépenses et position.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Vue du parc',
          texte: 'Parc > Vue du parc montre chaque véhicule en carte : son état, son chauffeur, son activité du moment et sa marge du mois. '
            + 'Cliquez sur un véhicule pour ouvrir sa fiche.',
          image: { src: IMG + 'vue-parc.webp', legende: 'Vue globale du parc : six véhicules, dont deux en mission.' }
        },
        {
          titre: 'Ajouter un véhicule',
          etapes: [
            '« + Nouveau véhicule » : seule l\'immatriculation est obligatoire, le reste peut se compléter plus tard.',
            'Marque, modèle, année, type et capacité ; carburant ; numéros de châssis et de moteur.',
            'Date et prix d\'achat, kilométrage initial : ils servent aux calculs d\'amortissement et de coût au kilomètre.',
            'Identifiant du traceur GPS, s\'il en a un.'
          ],
          image: { src: IMG + 'vehicule.webp', legende: 'Nouveau véhicule.' }
        },
        {
          titre: 'La fiche du véhicule',
          texte: 'Les onglets de la fiche regroupent ses recettes, ses dépenses, les relevés du compteur (odomètre) et sa position sur la carte.',
          image: { src: IMG + 'fiche-vehicule.webp', legende: 'Fiche d\'un véhicule et ses onglets.' }
        }
      ]
    },
    {
      id: 'chauffeurs',
      titre: 'Chauffeurs et affectations',
      resume: 'La fiche du chauffeur garde son permis, son contrat, son garant et ses pièces ; l\'affectation le lie à un véhicule.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Enregistrer un chauffeur',
          etapes: [
            'Exploitation > Chauffeurs, « + Nouveau chauffeur ».',
            'Identité (nom, prénoms, téléphone obligatoires), permis et sa date d\'expiration.',
            'Contrat et salaire, garant (personne à prévenir), pièces justificatives scannées.'
          ],
          image: { src: IMG + 'chauffeur.webp', legende: 'Fiche d\'un nouveau chauffeur.' },
          conseils: ['Un permis qui expire bientôt apparaît dans les alertes du tableau de bord.']
        },
        {
          titre: 'Affecter un chauffeur à un véhicule',
          etapes: [
            'Parc > Affectations, « + Nouvelle affectation ».',
            'Choisissez le véhicule, le chauffeur et la date de début, puis « Affecter ».',
            'Quand le chauffeur change de véhicule, « Clôturer » l\'affectation en cours : l\'historique reste.'
          ],
          image: { src: IMG + 'affectation.webp', legende: 'Affecter un chauffeur à un véhicule.' },
          conseils: ['Les recettes et dépenses d\'un véhicule reprennent d\'office son chauffeur affecté.']
        }
      ]
    },
    {
      id: 'recettes',
      titre: 'Enregistrer les recettes',
      resume: 'Chaque transport, location ou livraison payé se saisit comme une recette, rattachée à un véhicule et à un client.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Saisir une recette',
          etapes: [
            'Finances > Recettes, « + Nouvelle recette ».',
            'Véhicule et type de recette (transport, location, livraison…), puis le client.',
            'Détails du transport : dates, départ, destination, marchandise.',
            'Montant, date d\'encaissement et mode de paiement, puis « Enregistrer la recette ».'
          ],
          image: { src: IMG + 'recette.webp', legende: 'Nouvelle recette de transport : Nova dit ce qui manque avant d\'enregistrer.' },
          conseils: [
            'Une recette encaissée pour un client crée sa facture, déjà réglée : vous la retrouvez dans Facturation.',
            '« + Nouveau client » crée le client sans quitter la recette.'
          ]
        },
        {
          titre: 'Les clients',
          texte: 'Exploitation > Clients : entreprises, administrations, ONG ou particuliers, avec leur délai de paiement et leur plafond de crédit.',
          image: { src: IMG + 'recettes.webp', legende: 'Recettes du mois, chacune rattachée à sa facture.' }
        }
      ]
    },
    {
      id: 'depenses',
      titre: 'Enregistrer les dépenses',
      resume: 'Carburant, pneus, entretien, péages : la dépense d\'un véhicule pèse sur sa marge ; une charge générale, sur le résultat de l\'entreprise.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Saisir une dépense',
          etapes: [
            'Finances > Dépenses, « + Nouvelle dépense ».',
            'Choisissez « Véhicule » (carburant, entretien, pneus, péage…) ou « Charge générale » (loyer, salaires du bureau…).',
            'Pour un plein : station, litres, prix au litre et kilométrage au compteur. Le compteur est obligatoire : il sert au calcul de la consommation.',
            'Libellé, date, fournisseur, mode de paiement et justificatif.'
          ],
          image: { src: IMG + 'depense.webp', legende: 'Nouvelle dépense de carburant : les détails du plein.' },
          conseils: [
            '« À payer plus tard » crée une dette envers le fournisseur, à régler depuis Finances > Fournisseurs.',
            'Les charges qui reviennent chaque mois (assurance, loyer) s\'enregistrent une fois dans « Dépenses récurrentes ».'
          ]
        },
        {
          titre: 'Les fournisseurs',
          texte: 'Finances > Fournisseurs : garages, stations, assureurs. L\'onglet « Dettes à régler » liste ce qui reste dû, en une ou plusieurs fois.',
          image: { src: IMG + 'depenses.webp', legende: 'Dépenses du mois, par catégorie et par véhicule.' }
        }
      ]
    },
    {
      id: 'documents',
      titre: 'Suivre les documents',
      resume: 'Carte grise, assurance, visite technique, autorisations : Nova prévient avant l\'expiration.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Enregistrer un document',
          etapes: [
            'Parc > Documents, « + Nouveau document ».',
            'Rattachez-le à un véhicule ou à un chauffeur, choisissez le type et le libellé.',
            'Dates d\'émission et d\'expiration, coût, et le scan du justificatif.'
          ],
          image: { src: IMG + 'document.webp', legende: 'Enregistrer un document du parc.' }
        },
        {
          titre: 'Les échéances',
          texte: 'La liste affiche les jours restants avant chaque expiration, en rouge quand c\'est dépassé. Au renouvellement, enregistrez '
            + 'le nouveau document et archivez l\'ancien.',
          image: { src: IMG + 'documents.webp', legende: 'Documents du parc : une visite technique expirée, une assurance à renouveler.' }
        }
      ]
    },
    {
      id: 'maintenance',
      titre: 'Entretien, pneus et incidents',
      resume: 'Planifiez les entretiens au kilométrage ou à la date, suivez les pneus et les incidents de route.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Planifier un entretien',
          etapes: [
            'Parc > Maintenance, « + Planifier une intervention ».',
            'Véhicule, type (vidange, freins, révision…), échéance au kilométrage ou à la date, et périodicité.',
            'Le jour venu : « Atelier » met le véhicule en maintenance, « Réaliser » enregistre l\'intervention et planifie la suivante.'
          ],
          image: { src: IMG + 'intervention.webp', legende: 'Planifier une intervention.' }
        },
        {
          titre: 'Pneumatiques et incidents',
          texte: 'Les onglets Pneumatiques et Incidents suivent chaque pneu monté et chaque panne, accident ou crevaison, avec son coût '
            + 'et le temps d\'immobilisation.',
          image: { src: IMG + 'maintenance.webp', legende: 'Entretiens à venir : un dépassé, deux planifiés.' }
        }
      ]
    },
    {
      id: 'facturation',
      titre: 'Facturer et encaisser',
      resume: 'Les factures se génèrent depuis un contrat de location ou une mission, puis s\'émettent et se règlent en une ou plusieurs fois.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Générer une facture',
          etapes: [
            'Finances > Facturation, « + Générer une facture ».',
            'Choisissez la source (un contrat de location ou une mission) : la facture est créée en brouillon.',
            'Vérifiez-la, puis émettez-la : elle reçoit son numéro et son échéance.',
            'À chaque règlement du client, enregistrez le paiement : le reste dû se met à jour.'
          ],
          image: { src: IMG + 'facture.webp', legende: 'Générer une facture depuis un contrat ou une mission.' },
          conseils: ['« Actualiser les retards » repère les factures dont l\'échéance est dépassée.']
        },
        {
          titre: 'Suivre les factures',
          texte: 'La liste donne pour chaque facture son client, son échéance, son total et ce qui reste dû. « PDF » imprime la facture.',
          image: { src: IMG + 'facturation.webp', legende: 'Factures du parc et leur règlement.' }
        }
      ]
    },
    {
      id: 'rapports',
      titre: 'Rapports et carte du parc',
      resume: "Les rapports s'affichent à l'écran puis s'exportent en Excel, PDF ou CSV ; la carte suit les véhicules équipés d'un traceur.",
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Sortir un rapport',
          etapes: [
            'Parc automobile > Rapports : choisissez le rapport dans la liste (global, par véhicule, financier, recettes, dépenses, carburant…).',
            "Choisissez la période et, pour les rapports qui le permettent, un véhicule (sinon tout le parc) : le rapport s'affiche aussitôt.",
            "« Excel » et « CSV » reprennent le tableau affiché ; « PDF » donne l'édition détaillée, prête à imprimer."
          ],
          image: { src: IMG + 'rapports.webp', legende: 'Rapports du parc.' }
        },
        {
          titre: 'La carte du parc',
          texte: 'Parc > Carte du parc affiche en direct la position des véhicules dont le traceur GPS est déclaré sur la fiche, '
            + 'et l\'historique de leurs trajets par date.'
        }
      ]
    },
    {
      id: 'missions-chauffeur',
      titre: 'Mes missions',
      resume: 'Le chauffeur voit les missions qui lui sont confiées, les démarre au départ et les clôture à l\'arrivée.',
      profils: ['CHAUFFEUR'],
      rubriques: [
        {
          titre: 'Démarrer et clôturer une mission',
          etapes: [
            'Menu Mes missions : vos missions, avec le véhicule, le trajet et la date de départ.',
            'Au départ, « Démarrer » : le véhicule et vous passez « en mission ».',
            'À l\'arrivée, « Clôturer » : saisissez le compteur d\'arrivée et, si vous avez encaissé, la recette reçue.',
            '« Valider la clôture » met à jour le kilométrage du véhicule et vous libère pour la mission suivante.'
          ],
          image: { src: IMG + 'chauffeur-cloture.webp', legende: 'Clôture d\'une mission : compteur d\'arrivée et recette reçue.' },
          conseils: ['Le compteur d\'arrivée ne peut pas être inférieur à celui du départ.']
        }
      ]
    },
    {
      id: 'missions-gestion',
      titre: 'Planifier les missions',
      resume: 'Une mission confie un véhicule et un chauffeur à un trajet ; le chauffeur la démarre et la clôture depuis son compte.',
      profils: [...GESTION],
      rubriques: [
        {
          titre: 'Créer une mission',
          texte: 'Depuis Accueil > Direction, la carte des missions mène à la liste des missions. « + Nouvelle mission » : client, véhicule, '
            + 'chauffeur, type, départ, destination, date et recette prévue. Le chauffeur la voit dans « Mes missions » ; vous pouvez '
            + 'aussi la démarrer, la clôturer ou l\'annuler à sa place.',
          image: { src: IMG + 'missions.webp', legende: 'Les missions : planifiées, en cours et terminées.' }
        }
      ]
    }
  ]
};
