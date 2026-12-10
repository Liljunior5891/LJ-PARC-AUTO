import { Role } from '../../../core/models/models';
import { GuideModule } from './types';

const IMG = '/aide/presence/';
/** Les responsables de lieu (gestionnaire de parc, superviseur d'agence) ne voient que les employés de leurs lieux. */
const SUIVI: Role[] = ['ADMIN', 'GERANT', 'GESTIONNAIRE_PARC', 'SUPERVISEUR_AGENCE'];
const ADMINISTRATION: Role[] = ['ADMIN', 'GERANT'];

/** Guide de la Gestion de présence : pointage des arrivées par code QR et PIN. */
export const GUIDE_PRESENCE: GuideModule = {
  module: 'PRESENCE',
  titre: 'Gestion de présence',
  intro: 'Chaque employé pointe son arrivée avec un PIN personnel à 6 chiffres : soit en scannant avec son téléphone le code QR '
    + 'affiché sur la borne du lieu, soit en tapant son PIN directement sur la borne. Nova calcule les retards et les absences '
    + 'à partir de l\'horaire de l\'entreprise.',
  chapitres: [
    {
      id: 'jour',
      titre: 'Les présences du jour',
      resume: 'Qui est arrivé, à quelle heure, avec quel retard, et qui manque encore.',
      profils: SUIVI,
      rubriques: [
        {
          titre: 'Lire l\'écran',
          etapes: [
            'Présence > Présences du jour s\'ouvre sur aujourd\'hui. Les flèches ou le calendrier changent de jour.',
            'Les compteurs : présents sur attendus, à l\'heure, en retard (avec le retard cumulé), pas encore arrivés, absents.',
            'Cliquez sur un compteur pour ne garder que ces employés ; filtrez aussi par lieu, nom ou fonction.',
            'Le tableau donne l\'heure d\'arrivée, le retard, le lieu, et comment l\'employé a pointé : téléphone (avec sa distance au lieu) ou borne.'
          ],
          image: { src: IMG + 'jour.webp', legende: 'Présences du jour : 8 présents sur 10, dont 2 en retard.' },
          conseils: [
            'Avant l\'heure limite, un employé qui n\'a pas pointé est « pas encore arrivé » ; après, il est absent.',
            'Un responsable de lieu ne voit que les employés de ses lieux.'
          ]
        },
        {
          titre: 'L\'historique d\'un employé',
          texte: 'Présence > Employés, « Historique » sur la ligne de l\'employé : jours présents, retards, absences et ponctualité du mois, '
            + 'puis le détail jour par jour. Changez de mois avec les flèches.',
          image: { src: IMG + 'historique.webp', legende: 'Historique du mois : 78 % d\'arrivées à l\'heure.' }
        }
      ]
    },
    {
      id: 'pointer',
      titre: 'Pointer son arrivée',
      resume: 'Ce que fait l\'employé en arrivant : scanner le code QR avec son téléphone, ou taper son PIN sur la borne.',
      profils: SUIVI,
      rubriques: [
        {
          titre: 'Avec son téléphone',
          etapes: [
            'L\'employé scanne le code QR affiché sur la borne avec l\'appareil photo de son téléphone.',
            'La page de pointage s\'ouvre : il autorise la localisation. Il doit se trouver dans le rayon du lieu.',
            'Il tape son PIN à 6 chiffres : l\'arrivée est enregistrée, avec son éventuel retard.'
          ],
          image: { src: IMG + 'telephone.webp', legende: 'Pointage au téléphone : position trouvée, il reste à taper le PIN.' },
          conseils: [
            'Le code QR change toutes les 30 secondes : une photo du code ne sert plus quelques minutes après.',
            'L\'onglet « Mon historique » montre à l\'employé ses arrivées du mois, avec son PIN.'
          ]
        },
        {
          titre: 'Sur la borne',
          texte: 'Sans téléphone, l\'employé touche « Pointer ici avec mon PIN » sur la borne et tape son PIN. « Voir mon historique » '
            + 'lui montre ses arrivées du mois.',
          image: { src: IMG + 'borne-qr.webp', legende: 'La borne : le code QR du lieu et le pointage au PIN.' },
          conseils: ['Après plusieurs PIN faux, l\'appareil est bloqué quelques minutes.']
        }
      ]
    },
    {
      id: 'employes',
      titre: 'Les employés et leur PIN',
      resume: 'Enregistrez chaque employé, rattachez-le à ses lieux et remettez-lui son PIN.',
      profils: ADMINISTRATION,
      rubriques: [
        {
          titre: 'Ajouter un employé',
          etapes: [
            'Présence > Employés, « + Nouvel employé ».',
            'Pour un employé qui a déjà un compte dans Nova, choisissez-le dans « Convertir un compte utilisateur » : la fiche reprend son nom, son e-mail et son téléphone.',
            'Nom, fonction, service et date d\'embauche : avant cette date, l\'employé n\'est pas compté absent.',
            'Cochez les lieux où il peut pointer. Sans lieu coché, il peut pointer partout.',
            '« Enregistrer » : Nova affiche son PIN une seule fois. Remettez-le-lui, ou « Imprimer la carte ».'
          ],
          image: { src: IMG + 'employe.webp', legende: 'Nouvel employé.' }
        },
        {
          titre: 'PIN oublié, départ d\'un employé',
          texte: '« Nouveau PIN » remplace le PIN d\'un employé qui l\'a oublié ou divulgué : l\'ancien ne marche plus. Pour un départ, '
            + '« Modifier » puis décochez « Employé actif » : il ne peut plus pointer et n\'est plus compté absent ; son historique reste.',
          image: { src: IMG + 'employes.webp', legende: 'Les employés, leurs lieux et leurs actions.' }
        }
      ]
    },
    {
      id: 'lieux',
      titre: 'Lieux et bornes',
      resume: 'Chaque lieu de travail a sa position GPS, son rayon, ses responsables et sa borne.',
      profils: ADMINISTRATION,
      rubriques: [
        {
          titre: 'Créer un lieu',
          etapes: [
            'Présence > Lieux et bornes, « + Nouveau lieu ».',
            'Nom et adresse. Sur place, « Utiliser ma position actuelle » remplit la latitude et la longitude.',
            'Le rayon : distance maximale entre le téléphone et le lieu (100 m par défaut).',
            'Responsables du lieu : gestionnaires de parc ou superviseurs d\'agence, qui suivront les présences de ce lieu.'
          ],
          image: { src: IMG + 'lieu.webp', legende: 'Nouveau lieu de travail.' },
          conseils: ['Le pointage par téléphone est refusé tant que la position du lieu n\'est pas enregistrée.']
        },
        {
          titre: 'Installer la borne',
          etapes: [
            'Sur le lieu, « Borne » : donnez-lui un nom (par exemple « Tablette de l\'entrée »), puis « Créer et obtenir le code ».',
            'Sur la tablette, ouvrez l\'adresse affichée et saisissez le code à 6 chiffres, valable 15 minutes.',
            'La tablette affiche alors le code QR du lieu. Laissez-la allumée, branchée, en plein écran.'
          ],
          image: { src: IMG + 'lieux.webp', legende: 'Deux lieux : le bureau sans borne, le dépôt avec sa tablette.' },
          conseils: [
            '« Nouveau code » appaire une autre tablette : l\'ancienne est déconnectée. « Désactiver » arrête une borne perdue.',
            '« Secret » change la clé du code QR : les codes déjà affichés ou photographiés ne marchent plus.'
          ]
        }
      ]
    },
    {
      id: 'horaire',
      titre: 'L\'horaire',
      resume: 'Un horaire pour toute l\'entreprise, qui sert à calculer les retards et les absences.',
      profils: ['ADMIN'],
      rubriques: [
        {
          titre: 'Régler l\'horaire',
          etapes: [
            'Présence > Horaire : heure d\'arrivée prévue et tolérance. Arrivé dans ce délai, l\'employé est à l\'heure ; au-delà, le retard compte depuis l\'heure prévue.',
            'Heure limite : passé cette heure, un employé qui n\'a pas pointé est absent. S\'il arrive ensuite, son arrivée compte comme un gros retard.',
            'Cochez les jours travaillés, puis « Enregistrer ».'
          ],
          image: { src: IMG + 'horaire.webp', legende: 'Arrivée à 7 h 30, tolérance de 10 minutes, du lundi au samedi.' },
          conseils: ['Exemple : arrivée 07:30, tolérance 10 min. Arrivé à 07:40, l\'employé est à l\'heure ; à 07:45, il a 15 min de retard.']
        }
      ]
    }
  ]
};
