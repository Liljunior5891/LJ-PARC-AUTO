import { Role } from '../../../core/models/models';
import { GuideModule } from './types';

const IMG = '/aide/marketplace/';
const AVEC_BASE = ['POINT_DE_VENTE', 'GESTION_PARC'] as const;
const GESTION: Role[] = ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC'];

/**
 * Guide de la Marketplace. Elle se présente de trois façons : seule (produits saisis dans la boutique),
 * avec le point de vente (articles du catalogue, commandes traitées en caisse) ou avec le parc (location de véhicules).
 */
export const GUIDE_MARKETPLACE: GuideModule = {
  module: 'MARKETPLACE',
  titre: 'Marketplace',
  intro: 'La Marketplace donne à l\'entreprise une boutique en ligne, avec son adresse et son code QR, et une place sur la place '
    + 'de marché commune de Nova. Les clients commandent ou réservent sans créer de compte : un nom et un téléphone suffisent, '
    + 'puis ils suivent leur commande par un lien.',
  chapitres: [
    {
      id: 'boutique',
      titre: 'Ouvrir sa boutique',
      resume: 'L\'adresse, la vitrine, le retrait et la livraison, le paiement : tout se règle dans « Ma boutique ».',
      profils: GESTION,
      rubriques: [
        {
          titre: 'Régler la boutique',
          etapes: [
            'Ouvrez « Ma boutique » : dans le menu Marketplace, ou dans Administration si vous avez aussi le point de vente ou le parc.',
            'Choisissez l\'adresse de la boutique (minuscules, chiffres et tirets) : c\'est le lien que vous partagez à vos clients.',
            'Vitrine : nom affiché, rayon sur la place de marché, slogan, présentation et image de bandeau.',
            'Retrait en boutique et/ou livraison, avec ses frais et sa zone ; contacts, horaires et message affiché après une commande.',
            'Cochez « Boutique publiée » et enregistrez : elle est visible à son adresse et sur la place de marché.'
          ],
          image: { src: IMG + 'boutique.webp', legende: 'Ma boutique en ligne : adresse, publication, vitrine, et le code QR à partager.' },
          conseils: [
            '« Télécharger le code QR » : à imprimer sur vos affiches, cartes de visite et sacs. Vos clients commandent en le scannant.',
            'Décochez « Boutique publiée » pour la fermer, sans rien perdre.'
          ]
        }
      ]
    },
    {
      id: 'offres',
      titre: 'Mettre des produits en ligne',
      resume: 'Sans point de vente ni parc, les produits se saisissent directement dans la boutique.',
      profils: ['ADMIN', 'GERANT'],
      sansModules: [...AVEC_BASE],
      rubriques: [
        {
          titre: 'Ajouter un produit',
          etapes: [
            'Marketplace > Offres, « + Produit ».',
            'Titre, prix, unité de vente et quantité disponible (laissez-la vide pour ne pas suivre le stock).',
            'Catégorie : elle devient un rayon de la boutique. Description et photo.',
            '« En ligne » le rend visible ; « Mettre en avant » le place en tête de la boutique. Puis « Publier ».'
          ],
          image: { src: IMG + 'offre.webp', legende: 'Nouveau produit de la boutique.' },
          conseils: ['Quand la quantité disponible tombe à zéro, le produit s\'affiche « Épuisé » et ne peut plus être commandé.']
        },
        {
          titre: 'Les offres',
          texte: 'Chaque carte montre le prix, ce qui reste disponible et la case « En ligne », qui retire le produit de la boutique sans le supprimer.',
          image: { src: IMG + 'offres.webp', legende: 'Les offres de la boutique ; l\'étoile marque celles mises en avant.' }
        }
      ]
    },
    {
      id: 'commandes',
      titre: 'Traiter les commandes',
      resume: 'Chaque commande passe par Nouvelle, Confirmée, Prête, puis Livrée / retirée.',
      profils: ['ADMIN', 'GERANT'],
      sansModules: [...AVEC_BASE],
      rubriques: [
        {
          titre: 'Suivre les commandes',
          texte: 'Marketplace > Commandes : en haut, les commandes à confirmer et celles en cours. Le tableau donne le client, '
            + 'le mode de remise, le paiement, le total et le statut. Cliquez sur une ligne pour l\'ouvrir.',
          image: { src: IMG + 'commandes.webp', legende: 'Commandes en ligne : une nouvelle à confirmer, deux en cours.' }
        },
        {
          titre: 'Faire avancer une commande',
          etapes: [
            'Appelez le client si besoin (son téléphone est cliquable, WhatsApp à côté), puis « Confirmer la commande ».',
            'Quand elle est prête : « Marquer prête ». Pour une livraison, « Partie en livraison » au départ du livreur.',
            'À la remise : « Marquer payée » si le client règle à ce moment, puis « Remise au client » (ou « Livrée »).'
          ],
          image: { src: IMG + 'commande.webp', legende: 'Une commande ouverte : client, articles, et les boutons de l\'étape suivante.' },
          conseils: [
            'Chaque étape est visible par le client sur sa page de suivi. « Copier le lien de suivi du client » permet de le lui renvoyer.',
            '« Annuler la commande » demande un motif, que le client voit.'
          ]
        }
      ]
    },
    {
      id: 'pdv-produits',
      titre: 'Vendre en ligne avec le point de vente',
      resume: 'Les articles du catalogue se mettent en ligne d\'un clic : même prix, même photo, même stock qu\'au comptoir.',
      profils: ['ADMIN', 'GERANT'],
      avecUnDesModules: ['POINT_DE_VENTE'],
      rubriques: [
        {
          titre: 'Mettre un article en ligne',
          etapes: [
            'Point de vente > Stock > Produits : la colonne « Canal » porte une case par article.',
            'Cochez-la : l\'article apparaît dans la boutique, avec son prix de vente et ce qui reste en stock.',
            'Le filtre « Vente en ligne » ne montre que les articles en ligne, ou que ceux du comptoir.'
          ],
          image: { src: IMG + 'pdv-produits.webp', legende: 'Les produits du catalogue, avec leur canal de vente.' },
          conseils: [
            'Les commandes arrivent à la caisse, derrière le bouton « 🌐 En ligne » : voir le guide du Point de vente.',
            'La boutique ne prend commande que lorsqu\'une caisse est ouverte ; sinon elle affiche « Fermé pour le moment ».',
            'Dans Ventes, la colonne Canal et le filtre distinguent les ventes en ligne de celles du comptoir.'
          ]
        },
        {
          titre: 'La boutique',
          texte: 'Marketplace > Ma boutique règle l\'adresse, la vitrine, le retrait et la livraison, comme décrit au chapitre « Ouvrir sa boutique ».',
          image: { src: IMG + 'pdv-boutique.webp', legende: 'Ma boutique, dans l\'onglet Administration.' }
        }
      ]
    },
    {
      id: 'locations',
      titre: 'Louer des véhicules en ligne',
      resume: 'Avec le parc, la boutique propose des véhicules à la journée ; les clients envoient une demande de réservation.',
      profils: GESTION,
      avecUnDesModules: ['GESTION_PARC'],
      rubriques: [
        {
          titre: 'Proposer un véhicule',
          etapes: [
            'Ouvrez la fiche du véhicule (Parc > Vue du parc), section « Location en ligne ».',
            'Cochez « Location en ligne », puis le tarif par jour et la caution. Ajoutez des photos.',
            'Le véhicule apparaît dans la boutique, avec un bouton « Réserver ». La Vue du parc le marque d\'un badge « En ligne ».'
          ],
          image: { src: IMG + 'reserver.webp', legende: 'Côté client : la demande de réservation, avec l\'estimation et la caution.' }
        },
        {
          titre: 'Répondre aux demandes',
          etapes: [
            'Marketplace > Demandes de location (l\'icône 🌐 à côté de la cloche signale les nouvelles).',
            '« Accepter » réserve le véhicule sur ces dates ; vous pouvez ajuster le tarif par jour. Ou « Refuser », avec un motif que le client voit.',
            'Quand le client se présente, « Enregistrer la recette » ouvre une recette pré-remplie : sa fiche client est créée à ce moment. La demande passe à « Conclue ».'
          ],
          image: { src: IMG + 'locations.webp', legende: 'Demandes de location : deux nouvelles, une acceptée à conclure.' },
          conseils: ['Une demande acceptée sans recette avant sa date de début expire d\'elle-même et le véhicule est libéré.']
        }
      ]
    },
    {
      id: 'client',
      titre: 'Ce que voit le client',
      resume: 'La vitrine, le panier, la commande et la page de suivi, sans compte à créer.',
      profils: GESTION,
      rubriques: [
        {
          titre: 'La vitrine',
          texte: 'Le client arrive par le lien ou le code QR de la boutique, ou depuis la place de marché de Nova, qui regroupe '
            + 'toutes les boutiques par rayon et par ville. Il parcourt les rayons, cherche un produit et l\'ajoute au panier.',
          image: { src: IMG + 'vitrine.webp', legende: 'La vitrine de la boutique : présentation, modes de remise et rayons.' }
        },
        {
          titre: 'Commander',
          etapes: [
            'Le panier récapitule les articles ; « Commander » ouvre le formulaire.',
            'Le client donne son nom, ses prénoms et son téléphone, choisit le retrait ou la livraison (avec son adresse) et le paiement.',
            '« Envoyer la commande » : il reçoit le lien de sa page de suivi.'
          ],
          image: { src: IMG + 'commander.webp', legende: 'Finaliser la commande : coordonnées, remise et paiement.' }
        },
        {
          titre: 'Le suivi',
          texte: 'La page de suivi montre où en est la commande, son détail, et les contacts de la boutique (appel et WhatsApp).',
          image: { src: IMG + 'suivi.webp', legende: 'Page de suivi sur téléphone : la commande est prête à retirer.' },
          conseils: ['Le paiement mobile money en ligne ne sera proposé qu\'une fois un fournisseur de paiement branché sur la plateforme.']
        }
      ]
    }
  ]
};
