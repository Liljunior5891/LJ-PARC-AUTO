/** Module Point de vente : catalogue, stock, caisses et ventes. */

/** Ecran qui recoit les articles d'une categorie commandes a table. */
export type PostePreparation = 'AUCUN' | 'CUISINE' | 'BAR';

export const POSTES_PREPARATION: { valeur: PostePreparation; libelle: string; icone: string }[] = [
  { valeur: 'AUCUN', libelle: 'Servi directement', icone: '🙋' },
  { valeur: 'CUISINE', libelle: 'Cuisine', icone: '🍳' },
  { valeur: 'BAR', libelle: 'Bar', icone: '🍹' }
];

export interface CategoriePdv {
  id: number;
  nom: string;
  couleur?: string;
  ordre: number;
  actif: boolean;
  poste: PostePreparation;
  posteLibelle: string;
  icone?: string;
}

/** Pictogrammes proposes pour les categories, du comptoir a la cuisine. */
export const ICONES_CATEGORIES = [
  '🍽️', '🍗', '🍖', '🐟', '🍤', '🥩', '🍝', '🍚', '🥘', '🍲', '🥗', '🍔', '🍕', '🌮', '🥪', '🍟',
  '🍳', '🥐', '🍰', '🍨', '🍍', '🍉', '☕', '🍵', '🧃', '🥤', '🍺', '🍷', '🍸', '🥃', '🧊', '💧',
  '🛒', '🧴', '🧼', '🍬', '🥫', '🧂', '📦', '🔌'
];

/** Unites de mesure proposees sur la fiche article ; la valeur est celle imprimee sur les documents (20 caracteres au plus). */
export const UNITES_MESURE: { valeur: string; libelle: string }[] = [
  { valeur: 'piece', libelle: 'Piece' },
  { valeur: 'unite', libelle: 'Unite' },
  { valeur: 'lot', libelle: 'Lot' },
  { valeur: 'paire', libelle: 'Paire' },
  { valeur: 'douzaine', libelle: 'Douzaine' },
  { valeur: 'kg', libelle: 'Kilogramme (kg)' },
  { valeur: 'g', libelle: 'Gramme (g)' },
  { valeur: 'tonne', libelle: 'Tonne (t)' },
  { valeur: 'litre', libelle: 'Litre (L)' },
  { valeur: 'cl', libelle: 'Centilitre (cl)' },
  { valeur: 'ml', libelle: 'Millilitre (ml)' },
  { valeur: 'm', libelle: 'Metre (m)' },
  { valeur: 'cm', libelle: 'Centimetre (cm)' },
  { valeur: 'mm', libelle: 'Millimetre (mm)' },
  { valeur: 'm2', libelle: 'Metre carre (m²)' },
  { valeur: 'm3', libelle: 'Metre cube (m³)' },
  { valeur: 'sac', libelle: 'Sac' },
  { valeur: 'carton', libelle: 'Carton' },
  { valeur: 'boite', libelle: 'Boite' },
  { valeur: 'paquet', libelle: 'Paquet' },
  { valeur: 'bouteille', libelle: 'Bouteille' },
  { valeur: 'bidon', libelle: 'Bidon' },
  { valeur: 'seau', libelle: 'Seau' },
  { valeur: 'rouleau', libelle: 'Rouleau' },
  { valeur: 'botte', libelle: 'Botte' },
  { valeur: 'barre', libelle: 'Barre' },
  { valeur: 'feuille', libelle: 'Feuille' },
  { valeur: 'plat', libelle: 'Plat' },
  { valeur: 'portion', libelle: 'Portion' },
  { valeur: 'verre', libelle: 'Verre' },
  { valeur: 'heure', libelle: 'Heure' },
  { valeur: 'jour', libelle: 'Jour' },
  { valeur: 'forfait', libelle: 'Forfait' }
];

export interface CategorieRequete {
  nom: string;
  couleur?: string | null;
  ordre?: number;
  actif?: boolean;
  poste?: PostePreparation;
  icone?: string | null;
}

export interface ArticlePdv {
  id: number;
  code: string;
  codeBarres?: string;
  nom: string;
  categorieId?: number;
  categorieNom?: string;
  categorieCouleur?: string;
  prixVente: number;
  prixAchat?: number;
  unite?: string;
  suiviStock: boolean;
  /** Stock en magasin. */
  stockActuel: number;
  /** Vendu mais pas encore remis au client (quincaillerie). */
  stockReserve: number;
  /** Ce qui peut encore etre vendu : le stock moins le reserve. */
  stockDisponible: number;
  seuilAlerte?: number;
  stockBas: boolean;
  actif: boolean;
  /** Photo en data URL, reduite avant l'envoi. */
  image?: string | null;
  categorieIcone?: string;
  /** Achete pour les recettes, jamais vendu (restaurant). */
  ingredient?: boolean;
  /** Plat dont le stock et le cout viennent de ses ingredients. */
  recette?: boolean;
}

/** Ce qu'un plat prend a un ingredient, dans l'unite de stock de celui-ci. */
export interface LigneRecette {
  ingredientId: number;
  nom: string;
  unite?: string;
  quantite: number;
  /** Dernier cout d'achat connu. */
  coutUnitaire?: number;
}

export interface ArticleRequete {
  code?: string;
  codeBarres?: string;
  nom: string;
  categorieId?: number | null;
  prixVente: number;
  prixAchat?: number | null;
  unite?: string;
  suiviStock?: boolean;
  stockInitial?: number | null;
  seuilAlerte?: number | null;
  actif?: boolean;
  image?: string | null;
  /** Absent : inchange. */
  ingredient?: boolean;
}

export type TypeMouvementStock = 'ENTREE' | 'SORTIE' | 'PERTE' | 'INVENTAIRE' | 'VENTE' | 'RETOUR';

/** Mouvements saisis a la main ; ventes et retours viennent de la caisse, l'inventaire a son propre ecran. */
export const TYPES_MOUVEMENT_MANUELS: { valeur: TypeMouvementStock; libelle: string; aide: string }[] = [
  { valeur: 'ENTREE', libelle: 'Entree (reception)', aide: 'Quantite recue du fournisseur' },
  { valeur: 'SORTIE', libelle: 'Sortie', aide: 'Quantite retiree du stock' },
  { valeur: 'PERTE', libelle: 'Perte / casse', aide: 'Quantite perdue ou abimee' },
  { valeur: 'INVENTAIRE', libelle: 'Inventaire', aide: 'Quantite comptee en rayon : elle remplace le stock' }
];

export interface MouvementStock {
  id: number;
  articleId: number;
  articleCode: string;
  articleNom: string;
  type: TypeMouvementStock;
  typeLibelle: string;
  quantite: number;
  stockApres: number;
  coutUnitaire?: number;
  dateMouvement: string;
  motif?: string;
  venteId?: number;
  auteur?: string;
  lieuId?: number | null;
  lieuNom?: string | null;
  stockLieuApres?: number | null;
}

/** Origine d'un lot de cout d'achat. */
export type OrigineLot = 'STOCK_EXISTANT' | 'ENTREE' | 'INVENTAIRE' | 'RETOUR';

export const LIBELLES_ORIGINE_LOT: Record<OrigineLot, string> = {
  STOCK_EXISTANT: 'Stock existant',
  ENTREE: 'Entree',
  INVENTAIRE: "Surplus d'inventaire",
  RETOUR: 'Retour'
};

/** Lot de stock : une entree a son cout ; les ventes prennent d'abord les plus anciens. */
export interface LotStock {
  id: number;
  dateEntree: string;
  origine: OrigineLot;
  reference?: string | null;
  coutUnitaire?: number | null;
  quantiteInitiale: number;
  quantiteRestante: number;
}

export interface LotsArticle {
  articleId: number;
  /** Stock encore a vendre, reparti dans les lots. */
  quantite: number;
  valeur: number;
  /** Cout de la prochaine unite vendue : celui du plus ancien lot entame. */
  coutProchaineVente?: number | null;
  /** Vendu au-dela du stock (vente sur arrivage), couvert par la prochaine entree. */
  aCouvrir: number;
  lots: LotStock[];
}

// ------------------------------------------------- commandes fournisseurs

export type StatutCommandeFournisseur = 'EN_COURS' | 'PARTIELLE' | 'RECUE' | 'ANNULEE';

export const LIBELLES_STATUT_COMMANDE_FOURNISSEUR: Record<StatutCommandeFournisseur, string> = {
  EN_COURS: 'En attente de reception',
  PARTIELLE: 'Partiellement recue',
  RECUE: 'Receptionnee',
  ANNULEE: 'Annulee'
};

export interface CommandeFournisseurResume {
  id: number;
  numero: string;
  fournisseur: string;
  dateCommande: string;
  livraisonPrevue?: string;
  statut: StatutCommandeFournisseur;
  produits: number;
  total: number;
  recueLe?: string;
  fournisseurId?: number;
  /** Valeur recue a la reception : la dette envers le fournisseur. */
  montantRecu?: number;
  echeance?: string;
  /** Etat du paiement au fournisseur ; absent tant que la commande n'est pas receptionnee. */
  paiement?: EtatPaiementCommande;
  regle?: number;
  reste?: number;
}

export type EtatPaiementCommande = 'PAYEE' | 'PARTIELLE' | 'NON_PAYEE' | 'EN_RETARD';

export const LIBELLES_ETAT_PAIEMENT: Record<EtatPaiementCommande, string> = {
  PAYEE: 'Payee',
  PARTIELLE: 'Payee en partie',
  NON_PAYEE: 'Non payee',
  EN_RETARD: 'Paiement en retard'
};

export interface LigneCommandeFournisseur {
  id: number;
  articleId: number;
  articleCode: string;
  articleNom: string;
  unite?: string;
  quantite: number;
  coutUnitaire?: number;
  total: number;
  quantiteRecue?: number;
  stockActuel: number;
  /** Total tape a la commande, quand c'est lui qui fixe le cout. */
  totalSaisi?: number | null;
}

export interface CommandeFournisseurDetail {
  resume: CommandeFournisseurResume;
  note?: string;
  creePar?: string;
  recuePar?: string;
  annuleeLe?: string;
  lignes: LigneCommandeFournisseur[];
  /** Ce qui a ete paye au fournisseur et ce qu'il reste a payer. */
  paiement?: import('./achats').SituationPaiement;
  /** Nombre de receptions deja faites. */
  receptions?: number;
  /** Commande soldee incomplete : le reste a recevoir est abandonne. */
  soldeeLe?: string | null;
  soldeePar?: string | null;
  motifSolde?: string | null;
  /** Avance disponible chez le fournisseur. */
  avanceDisponible?: number;
}

export interface CommandeFournisseurRequete {
  fournisseurId?: number | null;
  fournisseur: string;
  dateCommande?: string;
  livraisonPrevue?: string | null;
  note?: string;
  lignes: { articleId: number; quantite: number; coutUnitaire?: number | null; total?: number | null }[];
}

/** Bilan d'une feuille d'inventaire validee. */
export interface BilanInventaire {
  comptes: number;
  corriges: number;
  ecarts: MouvementStock[];
}

export interface SaisieStock {
  articleId: number;
  type: TypeMouvementStock;
  quantite: number;
  coutUnitaire?: number | null;
  motif?: string;
  lieuId?: number | null;
}

/** COMPTE_CLIENT : achat paye avec l'argent depose par le client (caisse de quincaillerie seulement). */
export type ModePaiementPdv = 'ESPECES' | 'MOBILE_MONEY' | 'CARTE' | 'AUTRE' | 'COMPTE_CLIENT' | 'CHAMBRE';

/** Tuile ajoutee a la caisse quand l'hotel met le restaurant sur la note de la chambre. */
export const MODE_CHAMBRE = { valeur: 'CHAMBRE' as ModePaiementPdv, libelle: 'Chambre', icone: '🛏' };

export const MODES_PAIEMENT_PDV: { valeur: ModePaiementPdv; libelle: string; icone: string }[] = [
  { valeur: 'ESPECES', libelle: 'Especes', icone: '💵' },
  { valeur: 'MOBILE_MONEY', libelle: 'Mobile money', icone: '📱' },
  { valeur: 'CARTE', libelle: 'Carte', icone: '💳' },
  { valeur: 'AUTRE', libelle: 'Autre', icone: '🧾' }
];

export interface TotalMode {
  mode: ModePaiementPdv;
  libelle: string;
  total: number;
  nombre: number;
}

/** Compte du point de vente, a qui l'on affecte caisses et ecrans. */
export interface MembrePersonnel {
  id: number;
  nomComplet: string;
  /** Libelles des profils, pour l'affichage. */
  roles: string[];
  /** Codes des profils (CAISSIER, MAGASINIER...), pour filtrer. */
  codes: string[];
  actif: boolean;
}

/** Caisse creee par le gerant et affectee a des utilisateurs. */
export interface CaissePdv {
  id: number;
  nom: string;
  description?: string;
  actif: boolean;
  utilisateurs: MembrePersonnel[];
  /** Session en cours : qui tient la caisse en ce moment. */
  session?: { id: number; numero: string; caissierId: number; caissierNom: string; ouverteLe: string } | null;
  sessions: number;
  lieuId?: number | null;
  lieuNom?: string | null;
}

export interface CaisseRequete {
  nom: string;
  description?: string;
  actif?: boolean;
  /** Absent : les affectations restent telles quelles. */
  utilisateurIds?: number[];
  /** Magasin d'ou vend la caisse, quand l'entreprise a des entrepots. */
  lieuId?: number | null;
}

/** Billets ou pieces d'une valeur, comptes a l'ouverture ou a la fermeture. */
export interface CoupureSession {
  valeur: number;
  nature: 'Billet' | 'Piece';
  quantite: number;
  montant: number;
}

/** Entree ou sortie d'especes hors vente. */
export interface MouvementCaisse {
  id: number;
  type: 'ENTREE' | 'SORTIE';
  montant: number;
  motif: string;
  auteurNom: string;
  date: string;
}

/** Quantite comptee par valeur de billet ou de piece. */
export type Billettage = { valeur: number; quantite: number }[];

/** Ventes d'une session pour un produit. */
export interface VenteProduitSession {
  produit: string;
  quantite: number;
  total: number;
  commandes: number;
}

/** Resultat du comptage a l'aveugle, avant la fermeture. */
export interface ControleCaisse {
  montantCompte: number;
  especesAttendues: number;
  ecart: number;
  commandesEnCours: string[];
}

export interface SessionCaisse {
  id: number;
  numero: string;
  caisseId: number;
  caisseNom: string;
  /** Gerant qui a ouvert la session. */
  caissierId: number;
  caissierNom: string;
  statut: 'OUVERTE' | 'FERMEE';
  ouverteLe: string;
  fermeeLe?: string;
  fermeeParNom?: string;
  fondInitial: number;
  montantCompte?: number;
  montantTheorique?: number;
  ecart?: number;
  justificationEcart?: string;
  observations?: string;
  chiffreAffaires: number;
  nombreVentes: number;
  ventesAnnulees: number;
  entrees: number;
  sorties: number;
  especesAttendues: number;
  parMode: TotalMode[];
  mouvements: MouvementCaisse[];
  billettageOuverture: CoupureSession[];
  billettageFermeture: CoupureSession[];
  /** Commandes de table encore a regler, qui empechent la fermeture. */
  commandesEnCours: number;
  /** Quincaillerie : part des ventes laissee a credit, et reglements de clients recus (compris dans parMode). */
  creditAccorde?: number;
  reglementsRecus?: number;
  /** Rendu a des clients qui ont solde leur reste, deja deduit de parMode. */
  remboursements?: number;
  /** Sorties demandees et pas encore approuvees (validation des depenses de caisse) : elles ne pesent pas sur le tiroir. */
  sortiesEnAttente?: SortieEnAttenteSession[];
  /** Circuit des especes : recette de la fermeture qui attend d'etre versee. */
  recetteAVerser?: number;
}

export interface SortieEnAttenteSession {
  id: number;
  numero: string;
  montant: number;
  motif: string;
  auteurNom: string;
  demandeeLe: string;
  statut: 'ATTENTE_GERANT' | 'ATTENTE_ADMIN';
  viseePar?: string;
}

export interface LigneEncaissement {
  articleId: number;
  quantite: number;
  remise?: number;
  /** Conditionnement vendu (tonne, botte, carton) ; absent pour l'unite de base. */
  conditionnementId?: number | null;
  /** Quincaillerie : ce que le client emporte maintenant ; absent : toute la ligne. */
  quantiteLivree?: number | null;
}

export interface Encaissement {
  lignes: LigneEncaissement[];
  remise?: number;
  modePaiement: ModePaiementPdv;
  montantRecu?: number | null;
  referencePaiement?: string;
  clientNom?: string;
  /** Session de caisse choisie par le poste quand plusieurs sont ouvertes. */
  sessionId?: number | null;
  /** Commande de la boutique en ligne reglee par ce ticket (caisse boutique). */
  commandeEnLigneId?: number | null;
  /** Quincaillerie : compte client, et vente a credit avec son acompte. */
  clientId?: number | null;
  credit?: boolean;
  acompte?: number | null;
  /** Note de chambre : le sejour de l'hotel qui paiera au depart. */
  sejourId?: number | null;
  /** Part payee avec l'argent depose par le client. */
  depot?: number | null;
  /** Cle de la vente, reprise par sa copie hors ligne si la reponse se perd. */
  cleHorsLigne?: string;
  /** Le caissier a confirme la vente sur le stock reserve ou au-dela du stock. */
  stockConfirme?: boolean;
  /** Facture et recu sans le detail des remises (prix nets). */
  remisesMasquees?: boolean;
}

export interface LigneTicket {
  articleId: number;
  libelle: string;
  prixUnitaire: number;
  quantite: number;
  remise: number;
  total: number;
  conditionnementId?: number | null;
  /** Remis au client jusqu'ici ; le reste est a livrer. */
  quantiteLivree?: number;
}

export type StatutVente = 'VALIDEE' | 'ANNULEE';

/** Lot d'achat d'ou une vente a sorti la marchandise (FIFO), en unite de base. */
export interface LotVendu {
  dateEntree: string | null;
  reference: string | null;
  quantite: number;
  coutUnitaire: number | null;
  coutTotal: number | null;
  /** Vendu au-dela du stock, compte au dernier cout connu. */
  horsStock: boolean;
}

export interface CoutLigneVente {
  articleId: number;
  libelle: string;
  quantite: number;
  total: number;
  coutUnitaire: number | null;
  coutTotal: number | null;
  marge: number | null;
  plusieursCouts: boolean;
  lots: LotVendu[];
}

/** Cout d'achat FIFO et marge d'une vente (administrateur et gerant). */
export interface CoutsVente {
  total: number;
  coutTotal: number;
  marge: number;
  tauxMarge: number | null;
  coutIncomplet: boolean;
  lignes: CoutLigneVente[];
}

export interface Ticket {
  id: number;
  numero: string;
  dateVente: string;
  caissierNom: string;
  clientNom?: string;
  sessionNumero: string;
  lignes: LigneTicket[];
  totalBrut: number;
  remise: number;
  total: number;
  modePaiement: ModePaiementPdv;
  modePaiementLibelle: string;
  montantRecu?: number;
  monnaieRendue?: number;
  referencePaiement?: string;
  statut: StatutVente;
  annuleeLe?: string;
  annuleePar?: string;
  motifAnnulation?: string;
  /** Addition d'une table : la commande et la table servies. */
  commandeId?: number;
  tableNom?: string;
  /** Quincaillerie : compte client, paye a la vente, reste du et echeance. */
  clientId?: number | null;
  montantPaye?: number;
  resteDu?: number;
  echeance?: string | null;
  devisId?: number | null;
  /** Part payee avec l'argent depose par le client. */
  payeParDepot?: number | null;
  /** Facture et recu sans le detail des remises (prix nets). */
  remisesMasquees?: boolean;
}

export interface VenteResume {
  id: number;
  numero: string;
  dateVente: string;
  caissierNom: string;
  clientNom?: string;
  total: number;
  modePaiement: ModePaiementPdv;
  modePaiementLibelle: string;
  statut: StatutVente;
  sessionNumero: string;
  tableNom?: string;
  /** Vendue en ligne (Marketplace) plutot qu'au comptoir. */
  enLigne?: boolean;
  /** Reste du par le client sur une vente a credit. */
  resteDu?: number;
  echeance?: string | null;
}

export interface TableauBordPdv {
  debut: string;
  fin: string;
  chiffreAffaires: number;
  tickets: number;
  panierMoyen: number;
  ticketsAnnules: number;
  /** Cout d'achat des articles vendus. */
  coutVentes: number;
  margeBrute: number;
  margePourcent: number;
  /** Marchandises receptionnees des fournisseurs sur la periode. */
  achatsRecus: number;
  parMode: TotalMode[];
  meilleursArticles: { articleId: number; libelle: string; quantite: number; chiffreAffaires: number; marge: number }[];
  parJour: { date: string; chiffreAffaires: number; tickets: number }[];
  /** Un point par jour, ou par mois quand la periode depasse deux mois. */
  granularite: 'JOUR' | 'MOIS';
  evolution: { cle: string; libelle: string; chiffreAffaires: number; cout: number; marge: number; tickets: number }[];
  parHeure: { heure: number; chiffreAffaires: number; tickets: number }[];
  parCategorie: { libelle: string; couleur?: string; icone?: string; chiffreAffaires: number }[];
  derniersTickets: VenteResume[];
  articlesActifs: number;
  caissesOuvertes: number;
  caisses: number;
  ruptures: number;
  sousSeuil: number;
  commandesFournisseursEnCours: number;
  commandesFournisseursEnRetard: number;
  stockBas: ArticlePdv[];
  /** Service en salle, pour un point de vente en mode restaurant. */
  salle?: {
    tablesOccupees: number;
    tables: number;
    commandesOuvertes: number;
    enPreparation: number;
    pretesAServir: number;
    demandesClients: number;
  } | null;
  /** Part du chiffre d'affaires faite en ligne (Marketplace), le reste au comptoir. */
  chiffreEnLigne: number;
  ticketsEnLigne: number;
  chiffreComptoir: number;
  ticketsComptoir: number;
  /** Depenses valides de la periode ; benefice net = marge brute - depenses. */
  depenses: number;
  beneficeNet: number;
  beneficeNetPourcent: number;
  depensesParCategorie: { categorieId: number; categorie: string; icone?: string; total: number; nombre: number }[];
  /** Reste du aux fournisseurs (a l'instant) et part en retard. */
  detteFournisseurs: number;
  detteFournisseursEnRetard: number;
  /** Mois de depenses recurrentes dus et non payes. */
  depensesAPayer: number;
  depensesAPayerEnRetard: number;
}
