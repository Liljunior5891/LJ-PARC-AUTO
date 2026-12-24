import {
  HttpContextToken,
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpRequest
} from '@angular/common/http';
import { inject } from '@angular/core';
import { finalize, from, switchMap, tap, throwError } from 'rxjs';
import { DemandeConfirmation, OperationService } from './operation.service';

/** Requete d'ecriture envoyee sans confirmation ni suivi (rare : usage technique). */
export const SANS_SUIVI = new HttpContextToken<boolean>(() => false);

const ECRITURES = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

/** Message rendu a l'ecran appelant quand l'utilisateur renonce. */
export const MESSAGE_ANNULATION = "Action annulee : rien n'a ete enregistre.";

/**
 * Toute requete qui modifie des donnees passe par une confirmation, puis par
 * l'anneau de progression jusqu'a 100 %. La connexion et l'inscription en sont exclues, de meme
 * que les requetes qui suivent une operation deja confirmee (envois en chaine,
 * comme les pieces jointes d'un chauffeur).
 */
export const operationInterceptor: HttpInterceptorFn = (req, next) => {
  if (!ECRITURES.has(req.method) || req.url.includes('/auth/') || req.url.includes('/public/') || req.context.get(SANS_SUIVI)) {
    return next(req);
  }
  const operation = inject(OperationService);

  const envoyer = () => {
    operation.debuter();
    let erreur: string | null = null;
    return next(req).pipe(
      tap({
        error: (e: HttpErrorResponse) => (erreur = e.error?.message ?? 'Operation refusee par le serveur.')
      }),
      finalize(() => operation.terminer(erreur))
    );
  };

  if (operation.consommerPreConfirmation() || operation.estEnCours()) {
    return envoyer();
  }
  return from(operation.demander(decrire(req))).pipe(
    switchMap((accepte) =>
      accepte
        ? envoyer()
        : throwError(() => new HttpErrorResponse({
            status: 0,
            url: req.url,
            error: { message: MESSAGE_ANNULATION }
          }))
    )
  );
};

// --------------------------------------------------------------- libelles

interface Ressource {
  nom: string;
  /** Article defini : « le », « la », « l' ». */
  le: string;
  /** Article indefini : « un », « une ». */
  un: string;
}

const RESSOURCES: Record<string, Ressource> = {
  personnel: { nom: 'membre du personnel', le: 'le ', un: 'un ' },
  fetes: { nom: 'décor de fête', le: 'le ', un: 'un ' },
  camions: { nom: 'vehicule', le: 'le ', un: 'un ' },
  chauffeurs: { nom: 'chauffeur', le: 'le ', un: 'un ' },
  clients: { nom: 'client', le: 'le ', un: 'un ' },
  locations: { nom: 'contrat de location', le: 'le ', un: 'un ' },
  missions: { nom: 'mission', le: 'la ', un: 'une ' },
  recettes: { nom: 'recette', le: 'la ', un: 'une ' },
  depenses: { nom: 'depense', le: 'la ', un: 'une ' },
  factures: { nom: 'facture', le: 'la ', un: 'une ' },
  affectations: { nom: 'affectation', le: "l'", un: 'une ' },
  documents: { nom: 'document', le: 'le ', un: 'un ' },
  livraisons: { nom: 'livraison', le: 'la ', un: 'une ' },
  entretiens: { nom: 'intervention', le: "l'", un: 'une ' },
  pneus: { nom: 'pneu', le: 'le ', un: 'un ' },
  incidents: { nom: 'incident', le: "l'", un: 'un ' },
  utilisateurs: { nom: 'compte', le: 'le ', un: 'un ' },
  zones: { nom: 'zone', le: 'la ', un: 'une ' },
  alertes: { nom: 'alerte', le: "l'", un: 'une ' },
  societe: { nom: 'parametrage de la societe', le: 'le ', un: 'un ' },
  modules: { nom: 'module', le: 'le ', un: 'un ' },
  entreprises: { nom: 'entreprise', le: "l'", un: 'une ' },
  categories: { nom: 'categorie', le: 'la ', un: 'une ' },
  lieux: { nom: 'lieu', le: 'le ', un: 'un ' },
  articles: { nom: 'article', le: "l'", un: 'un ' },
  ventes: { nom: 'commande', le: 'la ', un: 'une ' },
  mouvements: { nom: 'mouvement de stock', le: 'le ', un: 'un ' },
  sessions: { nom: 'caisse', le: 'la ', un: 'une ' },
  salles: { nom: 'salle', le: 'la ', un: 'une ' },
  tables: { nom: 'table', le: 'la ', un: 'une ' },
  commandes: { nom: 'commande', le: 'la ', un: 'une ' },
  lignes: { nom: 'article de la commande', le: "l'", un: 'un ' },
  caisses: { nom: 'caisse', le: 'la ', un: 'une ' },
  ecrans: { nom: 'ecran de preparation', le: "l'", un: 'un ' },
  offres: { nom: 'offre', le: "l'", un: 'une ' },
  boutique: { nom: 'boutique en ligne', le: 'la ', un: 'une ' },
  soldes: { nom: 'solde du reste', le: 'le ', un: 'un ' },
  conges: { nom: 'absence autorisée', le: "l'", un: 'une ' },
  'jours-feries': { nom: 'jour férié', le: 'le ', un: 'un ' },
  pointages: { nom: 'arrivée', le: "l'", un: 'une ' },
  cahier: { nom: 'leçon', le: 'la ', un: 'une ' },
  services: { nom: 'service', le: 'le ', un: 'un ' },
  abonnements: { nom: 'abonnement', le: "l'", un: 'un ' },
  livres: { nom: 'livre', le: 'le ', un: 'un ' },
  emprunts: { nom: 'prêt', le: 'le ', un: 'un ' }
};

/** Actions designees par le dernier segment de l'adresse. */
const ACTIONS: Record<string, (r: Ressource) => DemandeConfirmation> = {
  cloture: (r) => ({ titre: `Cloturer ${r.le}${r.nom} ?`, libelleAction: 'Cloturer' }),
  demarrage: (r) => ({ titre: `Demarrer ${r.le}${r.nom} ?`, libelleAction: 'Demarrer' }),
  activation: (r) => ({ titre: r.nom === 'compte' ? 'Changer l\'acces de ce compte ?' : `Activer ${r.le}${r.nom} ?`,
    libelleAction: 'Valider' }),
  annulation: (r) => ({ titre: `Annuler ${r.le}${r.nom} ?`, message: 'Cette action ne peut pas etre defaite.',
    libelleAction: 'Annuler definitivement', danger: true }),
  emission: () => ({ titre: 'Emettre la facture ?', message: 'Une facture emise n\'est plus modifiable.',
    libelleAction: 'Emettre' }),
  paiements: () => ({ titre: 'Enregistrer ce reglement ?', libelleAction: 'Enregistrer' }),
  confirmation: () => ({ titre: 'Valider la preuve de livraison ?', libelleAction: 'Valider' }),
  'client-present': () => ({ titre: 'Installer ce client dans la chambre ?', libelleAction: 'Installer' }),
  realisation: () => ({ titre: 'Valider la realisation de l\'intervention ?', libelleAction: 'Valider' }),
  traitement: (r) => ({ titre: `Traiter ${r.le}${r.nom} ?`, libelleAction: 'Traiter' }),
  montage: () => ({ titre: 'Monter ce pneu ?', libelleAction: 'Monter' }),
  depose: () => ({ titre: 'Deposer ce pneu ?', libelleAction: 'Deposer' }),
  kilometrage: () => ({ titre: 'Mettre a jour le kilometrage ?', libelleAction: 'Mettre a jour' }),
  statut: (r) => ({ titre: `Changer le statut ${r.le === "l'" ? 'de l\'' : 'du '}${r.nom} ?`, libelleAction: 'Changer' }),
  'mot-de-passe': () => ({ titre: 'Changer le mot de passe ?', libelleAction: 'Changer' }),
  retards: () => ({ titre: 'Actualiser les retards de paiement ?', libelleAction: 'Actualiser' }),
  'depuis-contrat': () => ({ titre: 'Generer la facture du contrat ?', libelleAction: 'Generer' }),
  'depuis-mission': () => ({ titre: 'Generer la facture de la mission ?', libelleAction: 'Generer' }),
  location: () => ({ titre: 'Enregistrer la recette et son contrat de location ?', libelleAction: 'Enregistrer' }),
  absents: () => ({ titre: 'Marquer absents les élèves non arrivés ?',
    message: 'Une absence est notée pour chaque cours du jour ; les parents sont prévenus si ce message est activé.', libelleAction: 'Marquer absents' }),
  'annee-suivante': () => ({ titre: "Préparer l'année suivante ?", libelleAction: 'Préparer' }),
  passages: () => ({ titre: 'Appliquer ces décisions ?',
    message: "Les élèves admis et redoublants sont réinscrits dans la classe choisie de l'année suivante.", libelleAction: 'Appliquer' }),
  certificats: () => ({ titre: 'Délivrer ce document ?', message: 'Il reçoit un numéro et reste au registre.', libelleAction: 'Délivrer' }),
  accepter: () => ({ titre: 'Accepter cette préinscription ?', message: "L'élève est créé et inscrit ; le parent est prévenu.", libelleAction: 'Accepter' }),
  refuser: () => ({ titre: 'Refuser cette préinscription ?', message: 'Le parent reçoit le motif.', libelleAction: 'Refuser', danger: true }),
  retour: () => ({ titre: 'Enregistrer le retour de ce livre ?', libelleAction: 'Enregistrer' }),
  rappels: () => ({ titre: 'Envoyer les rappels aux parents ?', message: 'Un message par livre en retard.', libelleAction: 'Envoyer' }),
  positions: () => ({ titre: 'Enregistrer le plan de salle ?', libelleAction: 'Enregistrer' }),
  PRODUITS: () => ({ titre: 'Importer les produits ?',
    message: 'Les produits du fichier sont crees ou mis a jour dans le catalogue.', libelleAction: 'Importer' }),
  STOCK: () => ({ titre: 'Importer le stock compte ?',
    message: 'Le stock des produits du fichier sera remplace par la quantite indiquee.', libelleAction: 'Importer' }),
  pin: () => ({ titre: 'Enregistrer le code PIN de caisse ?', libelleAction: 'Enregistrer' }),
  reception: () => ({ titre: 'Receptionner la commande ?',
    message: 'Les quantites recues entrent en stock ; la commande ne sera plus modifiable.', libelleAction: 'Receptionner' }),
  inventaire: () => ({ titre: "Valider l'inventaire ?",
    message: 'Le stock des articles comptes sera remplace par la quantite saisie.', libelleAction: 'Valider' }),
  jeton: () => ({ titre: 'Renouveler ce code QR ?',
    message: "L'ancien code imprime ne fonctionnera plus : il faudra imprimer le nouveau.", libelleAction: 'Renouveler',
    danger: true }),
  reglages: () => ({ titre: 'Enregistrer les reglages de la commande par code QR ?', libelleAction: 'Enregistrer' }),
  refus: () => ({ titre: 'Refuser la commande du client ?', message: 'Les articles demandes depuis la table seront retires.',
    libelleAction: 'Refuser', danger: true }),
  soldes: () => ({ titre: 'Solder le reste de cette commande ?',
    message: 'La vente est corrigee, la marchandise redevient disponible et le surplus eventuel est rembourse au client.',
    libelleAction: 'Solder', danger: true }),
  variante: () => ({ titre: "Changer le type d'activite ?",
    message: "Les ecrans du module s'adaptent a votre metier ; vos donnees sont conservees.", libelleAction: 'Changer' })
};

/** Titre et bouton de la confirmation, deduits de la methode et de l'adresse. */
function decrire(req: HttpRequest<unknown>): DemandeConfirmation {
  const segments = new URL(req.url, window.location.origin).pathname
    .split('/')
    .filter((s) => s && s !== 'api');
  const ressource = [...segments].reverse().map((s) => RESSOURCES[s]).find(Boolean)
    ?? { nom: 'element', le: "l'", un: 'un ' };
  const dernier = segments[segments.length - 1] ?? '';

  if (dernier === 'logo') {
    return req.method === 'DELETE'
      ? { titre: 'Retirer le logo de la societe ?', libelleAction: 'Retirer', danger: true }
      : { titre: 'Remplacer le logo de la societe ?', libelleAction: 'Remplacer' };
  }
  if (dernier === 'activation' && segments.includes('modules') && req.method === 'DELETE') {
    return { titre: 'Desactiver ce module ?', message: 'Il disparait du menu ; ses donnees sont conservees.',
      libelleAction: 'Desactiver', danger: true };
  }
  if (dernier === 'sessions' && req.method === 'POST') {
    return { titre: 'Ouvrir la session de caisse ?',
      message: 'Le fond compte servira au controle des especes a la fermeture ; le personnel de la caisse pourra encaisser.',
      libelleAction: 'Ouvrir' };
  }
  if (segments.includes('sessions') && dernier === 'mouvements') {
    return { titre: "Enregistrer ce mouvement d'especes ?",
      message: 'Il figurera dans le rapport de caisse et modifie les especes attendues a la fermeture.',
      libelleAction: 'Enregistrer' };
  }
  if (segments.includes('sessions') && dernier === 'cloture') {
    return { titre: 'Fermer la session de caisse ?',
      message: 'Plus aucune vente ne sera possible sur cette caisse avant une nouvelle ouverture.',
      libelleAction: 'Fermer la caisse' };
  }
  if (segments[0] === 'examen') {
    return decrireExamen(req.method, segments);
  }
  if (segments.includes('comptes-speciaux') || segments.includes('mes-produits-finances')) {
    return decrireProduitsFinances(req.method, segments);
  }
  if (segments.includes('marketplace')) {
    const marketplace = decrireMarketplace(req.method, dernier);
    if (marketplace) {
      return marketplace;
    }
  }
  const action = ACTIONS[dernier];
  if (action) {
    return action(ressource);
  }
  switch (req.method) {
    case 'POST':
      return {
        titre: `Enregistrer ${ressource.un}${ressource.nom} ?`,
        message: 'Verifiez les informations saisies avant de valider.',
        libelleAction: 'Enregistrer'
      };
    case 'DELETE':
      return {
        titre: `Supprimer ${ressource.le}${ressource.nom} ?`,
        message: 'Cette action retire l\'element des listes en cours.',
        libelleAction: 'Supprimer',
        danger: true
      };
    default:
      return {
        titre: `Enregistrer les modifications ${ressource.le === "l'" ? 'de l\'' : ressource.le === 'la ' ? 'de la ' : 'du '}${ressource.nom} ?`,
        libelleAction: 'Enregistrer'
      };
  }
}

/** Noms des elements de Nova Examen, par segment d'adresse. */
const RESSOURCES_EXAMEN: Record<string, Ressource> = {
  etablissements: { nom: 'etablissement', le: "l'", un: 'un ' },
  annees: { nom: 'annee scolaire', le: "l'", un: 'une ' },
  periodes: { nom: 'periode', le: 'la ', un: 'une ' },
  filieres: { nom: 'filiere', le: 'la ', un: 'une ' },
  classes: { nom: 'classe', le: 'la ', un: 'une ' },
  matieres: { nom: 'matiere', le: 'la ', un: 'une ' },
  profs: { nom: 'professeur', le: 'le ', un: 'un ' },
  eleves: { nom: 'eleve', le: "l'", un: 'un ' },
  examens: { nom: 'examen', le: "l'", un: 'un ' },
  questions: { nom: 'question', le: 'la ', un: 'une ' }
};

/** Operations de Nova Examen : l'adresse dit l'action, le titre la nomme. */
/** Comptes des produits finances par les associes, et l'espace de l'associe. */
function decrireProduitsFinances(methode: string, segments: string[]): DemandeConfirmation {
  const dernier = segments[segments.length - 1] ?? '';
  const dansRetraits = segments.includes('retraits');
  switch (dernier) {
    case 'assistant':
      return { titre: 'Creer le compte de produits finances ?',
        message: 'Ses produits, ses financeurs, leurs parts de marge et la repartition du stock seront enregistres.',
        libelleAction: 'Creer' };
    case 'perimetre':
      return { titre: 'Enregistrer les produits du compte ?',
        message: "Le stock d'un produit qui change de compte suit au cout d'achat.", libelleAction: 'Enregistrer' };
    case 'financeurs':
      return { titre: 'Enregistrer les financeurs ?', libelleAction: 'Enregistrer' };
    case 'ecritures':
      return { titre: "Ajouter cet argent au compte ?", libelleAction: 'Ajouter' };
    case 'retraits':
      return { titre: 'Envoyer la demande ?', message: "L'administrateur la valide avec le versement.", libelleAction: 'Envoyer' };
    case 'validation':
      return { titre: 'Valider et verser ?', message: "L'argent sort de la tresorerie et du compte.", libelleAction: 'Valider' };
    case 'refus':
      return { titre: 'Refuser la demande ?', libelleAction: 'Refuser', danger: true };
    case 'annulation':
      return dansRetraits
        ? { titre: 'Annuler ?', libelleAction: 'Annuler', danger: true }
        : { titre: "Annuler l'ecriture ?", message: 'Elle reste visible, barree, dans le releve.', libelleAction: 'Annuler', danger: true };
    case 'activation':
      return { titre: "Changer l'etat du compte ?", libelleAction: 'Confirmer' };
    default:
      return methode === 'PUT'
        ? { titre: 'Renommer le compte ?', libelleAction: 'Enregistrer' }
        : { titre: 'Creer le compte ?', libelleAction: 'Creer' };
  }
}

function decrireExamen(methode: string, segments: string[]): DemandeConfirmation {
  const dernier = segments[segments.length - 1] ?? '';
  switch (dernier) {
    case 'publication':
      return methode === 'DELETE'
        ? { titre: 'Retirer la publication des notes ?', message: 'Les eleves ne verront plus leur note ni leur copie corrigee.',
          libelleAction: 'Retirer', danger: true }
        : { titre: 'Publier les notes ?', libelleAction: 'Publier' };
    case 'deblocage':
      return { titre: 'Debloquer la copie ?', message: "L'eleve peut reprendre la ou il en etait.", libelleAction: 'Debloquer' };
    case 'temps':
      return { titre: "Accorder du temps a l'eleve ?", libelleAction: 'Accorder' };
    case 'remise':
      return { titre: "Remettre la copie a la place de l'eleve ?",
        message: "Ses reponses deja enregistrees sont gardees ; il ne pourra plus rien changer.", libelleAction: 'Remettre', danger: true };
    case 'mot-de-passe':
      return { titre: "Donner un nouveau mot de passe a l'eleve ?",
        message: "L'ancien ne marchera plus : remettez-lui le nouveau, il le changera a sa connexion.", libelleAction: 'Generer' };
    case 'ordre':
      return { titre: "Enregistrer le nouvel ordre des questions ?", libelleAction: 'Enregistrer' };
    case 'media':
      return methode === 'DELETE'
        ? { titre: 'Retirer le media de la question ?', libelleAction: 'Retirer', danger: true }
        : { titre: 'Joindre ce media a la question ?', libelleAction: 'Joindre' };
    case 'suggestion':
      return { titre: "Demander une proposition de note a l'IA ?",
        message: 'La reponse de l\'eleve lui est envoyee ; vous gardez la decision.', libelleAction: 'Demander' };
    case 'copies-hors-ligne':
      return { titre: 'Importer ces copies ?', message: 'Copies enregistrees sans internet sur un appareil ou un kit de salle.',
        libelleAction: 'Importer' };
    case 'preparations':
      return { titre: 'Annuler les sujets telecharges ?',
        message: "Les questions redeviennent modifiables. Chaque eleve doit se reconnecter pour retelecharger le sujet, "
          + "et le kit de salle doit importer un nouveau paquet.", libelleAction: 'Annuler les telechargements', danger: true };
    case 'paquets':
      return { titre: "Importer le paquet de l'examen sur le kit ?",
        message: "Examen, questions et eleves sont ajoutes ou mis a jour ; les copies deja commencees sont gardees.", libelleAction: 'Importer' };
    case 'envoi':
      return { titre: 'Envoyer les copies au serveur maintenant ?', message: 'Sans internet, le kit garde tout et reessaie seul.',
        libelleAction: 'Envoyer' };
    case 'import':
      return segments.includes('questions')
        ? { titre: 'Importer les questions du fichier ?', message: 'Elles sont ajoutees a la fin de l\'examen.', libelleAction: 'Importer' }
        : { titre: 'Importer les eleves du fichier ?', message: 'Rien n\'est cree si une seule ligne est en erreur.', libelleAction: 'Importer' };
  }
  if (segments.includes('correction') && segments.includes('copies')) {
    return { titre: 'Enregistrer la correction de la copie ?', libelleAction: 'Enregistrer' };
  }
  const ressource = [...segments].reverse().map((s) => RESSOURCES_EXAMEN[s]).find(Boolean)
    ?? { nom: 'element', le: "l'", un: 'un ' };
  const de = ressource.le === "l'" ? "de l'" : ressource.le === 'la ' ? 'de la ' : 'du ';
  switch (methode) {
    case 'POST':
      return { titre: `Creer ${ressource.un}${ressource.nom} ?`, libelleAction: 'Creer' };
    case 'DELETE':
      return { titre: `Supprimer ${ressource.le}${ressource.nom} ?`, message: 'Cette action ne peut pas etre defaite.',
        libelleAction: 'Supprimer', danger: true };
    default:
      return { titre: `Enregistrer les modifications ${de}${ressource.nom} ?`, libelleAction: 'Enregistrer' };
  }
}

/** Operations de la Marketplace dont l'adresse seule ne dit pas assez. */
function decrireMarketplace(methode: string, dernier: string): DemandeConfirmation | null {
  switch (dernier) {
    case 'boutique':
      return { titre: 'Enregistrer les reglages de la boutique en ligne ?', libelleAction: 'Enregistrer' };
    case 'articles':
      return { titre: 'Publier ces articles dans la boutique ?',
        message: 'Ils gardent le prix, la photo et le stock du point de vente.', libelleAction: 'Publier' };
    case 'paiement':
      return { titre: 'Marquer la commande comme payee ?', libelleAction: 'Marquer payee' };
    case 'accepter':
      return { titre: 'Accepter la demande de location ?',
        message: 'Le contrat de location est cree en brouillon ; le client voit la reponse sur son lien de suivi.',
        libelleAction: 'Accepter' };
    case 'refuser':
      return { titre: 'Refuser la demande de location ?', message: 'Le client voit la reponse sur son lien de suivi.',
        libelleAction: 'Refuser', danger: true };
    case 'offres':
      return methode === 'POST' ? { titre: 'Publier cette offre dans la boutique ?', libelleAction: 'Publier' } : null;
    default:
      return null;
  }
}
