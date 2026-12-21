package tg.parcauto.api.comptabilite;

import java.util.List;
import java.util.Map;

/**
 * Plan SYSCOHADA revise precharge dans chaque entreprise (comptes principaux,
 * completables) et comptes utilises par les ecritures automatiques.
 */
public final class PlanSyscohada {

    private PlanSyscohada() {
    }

    // Comptes des ecritures automatiques.
    public static final String CAPITAL = "1013";
    public static final String FOURNISSEURS = "4011";
    public static final String FOURNISSEURS_AVANCES = "4091";
    public static final String CLIENTS = "4111";
    public static final String CLIENTS_AVANCES = "4191";
    public static final String PERSONNEL_AVANCES = "4211";
    public static final String PERSONNEL_REMUNERATIONS = "4221";
    public static final String CNSS = "4311";
    public static final String TVA_COLLECTEE = "4431";
    public static final String TVA_DEDUCTIBLE = "4452";
    public static final String IMPOTS_RETENUS = "4472";
    public static final String ASSOCIES_COMPTES_COURANTS = "4621";
    public static final String BANQUE = "5211";
    public static final String MOBILE_MONEY = "5212";
    public static final String CAISSE = "5711";
    public static final String COFFRE = "5712";
    public static final String FONDS_RESERVE = "5713";
    public static final String ACHATS_MARCHANDISES = "6011";
    public static final String CHARGES_DIVERSES = "6388";
    public static final String SALAIRES = "6611";
    public static final String CHARGES_SOCIALES = "6641";
    public static final String VENTES_MARCHANDISES = "7011";
    public static final String PRESTATIONS = "7061";

    /** Classes du plan et leur nom. */
    public static final Map<Character, String> CLASSES = Map.of(
            '1', "Comptes de ressources durables", '2', "Comptes d'actif immobilise", '3', "Comptes de stocks",
            '4', "Comptes de tiers", '5', "Comptes de tresorerie", '6', "Comptes de charges des activites ordinaires",
            '7', "Comptes de produits des activites ordinaires", '8', "Comptes des autres charges et des autres produits");

    public static final List<String[]> COMPTES = List.of(
            c("1013", "Capital souscrit, appele, verse"), c("1061", "Reserve legale"), c("1068", "Autres reserves"),
            c("1101", "Report a nouveau crediteur"), c("1291", "Report a nouveau debiteur"),
            c("1301", "Resultat net : benefice"), c("1309", "Resultat net : perte"),
            c("1621", "Emprunts aupres des etablissements de credit"), c("1661", "Interets courus sur emprunts"),
            c("2131", "Logiciels"), c("2311", "Batiments industriels, agricoles, administratifs et commerciaux"),
            c("2412", "Materiel et outillage"), c("2441", "Materiel de bureau"), c("2444", "Mobilier de bureau"),
            c("2451", "Materiel automobile"), c("2452", "Materiel ferroviaire"), c("2751", "Depots et cautionnements verses"),
            c("2845", "Amortissements du materiel de transport"), c("2844", "Amortissements du materiel et mobilier"),
            c("3111", "Marchandises"), c("3211", "Matieres premieres"), c("3351", "Fournitures de magasin"),
            c("4011", "Fournisseurs, dettes en compte"), c("4081", "Fournisseurs, factures non parvenues"),
            c("4091", "Fournisseurs, avances et acomptes verses"),
            c("4111", "Clients"), c("4161", "Creances litigieuses"), c("4181", "Clients, factures a etablir"),
            c("4191", "Clients, avances et acomptes recus"),
            c("4211", "Personnel, avances et acomptes"), c("4221", "Personnel, remunerations dues"),
            c("4281", "Personnel, dettes provisionnees pour conges a payer"),
            c("4311", "Securite sociale (CNSS)"), c("4381", "Organismes sociaux, charges a payer"),
            c("4411", "Etat, impot sur les benefices"), c("4421", "Etat, impots et taxes"),
            c("4431", "Etat, TVA facturee sur ventes"), c("4441", "Etat, TVA due"), c("4449", "Etat, credit de TVA a reporter"),
            c("4452", "Etat, TVA recuperable sur achats"), c("4454", "Etat, TVA recuperable sur services exterieurs"),
            c("4472", "Etat, impots retenus a la source (IRPP)"),
            c("4621", "Associes, comptes courants"), c("4711", "Debiteurs divers"), c("4721", "Crediteurs divers"),
            c("4761", "Charges constatees d'avance"), c("4771", "Produits constates d'avance"),
            c("5211", "Banque"), c("5212", "Mobile money"), c("5311", "Cheques postaux"),
            c("5711", "Caisse"), c("5712", "Coffre du gerant"), c("5713", "Fonds de reserve"),
            c("5851", "Virements de fonds"),
            c("6011", "Achats de marchandises"), c("6021", "Achats de matieres premieres"),
            c("6031", "Variation des stocks de marchandises"), c("6042", "Matieres combustibles (carburant)"),
            c("6047", "Fournitures de bureau"), c("6051", "Fournitures non stockables : eau"),
            c("6052", "Fournitures non stockables : electricite"), c("6053", "Autres energies"),
            c("6054", "Fournitures d'entretien non stockables"), c("6056", "Achats de petit materiel et outillage"),
            c("6058", "Achats de travaux, materiels et equipements"),
            c("6111", "Transports sur achats"), c("6141", "Transports du personnel"), c("6181", "Voyages et deplacements"),
            c("6221", "Locations de terrains"), c("6222", "Locations de batiments"), c("6223", "Locations de materiels"),
            c("6241", "Entretien et reparations des biens immobiliers"), c("6242", "Entretien et reparations des biens mobiliers"),
            c("6251", "Assurances multirisques"), c("6252", "Assurances materiel de transport"),
            c("6271", "Annonces, insertions"), c("6281", "Frais de telephone"), c("6282", "Frais de telex"),
            c("6283", "Frais de telecopie"), c("6311", "Frais sur titres"), c("6313", "Locations de coffres"),
            c("6318", "Autres frais bancaires"), c("6324", "Honoraires"), c("6328", "Divers frais"),
            c("6371", "Remunerations de personnel exterieur"), c("6388", "Autres charges externes"),
            c("6411", "Impots fonciers et taxes annexes"), c("6412", "Patentes, licences et taxes annexes"),
            c("6413", "Taxes sur appointements et salaires"), c("6418", "Autres impots et taxes directs"),
            c("6511", "Pertes sur creances clients"), c("6581", "Jetons de presence"), c("6588", "Autres charges diverses"),
            c("6611", "Appointements, salaires et commissions"), c("6612", "Primes et gratifications"),
            c("6613", "Conges payes"), c("6638", "Autres indemnites et avantages"),
            c("6641", "Charges sociales sur remuneration du personnel national"),
            c("6711", "Interets des emprunts"), c("6741", "Escomptes accordes"),
            c("6811", "Dotations aux amortissements des immobilisations incorporelles"),
            c("6813", "Dotations aux amortissements des immobilisations corporelles"),
            c("7011", "Ventes de marchandises"), c("7019", "Rabais, remises et ristournes accordes"),
            c("7061", "Services vendus (prestations)"), c("7062", "Locations de vehicules"),
            c("7071", "Ports, emballages et autres frais factures"), c("7581", "Jetons de presence recus"),
            c("7588", "Autres produits divers"), c("7711", "Interets de prets"),
            c("8111", "Valeurs comptables des cessions d'immobilisations"), c("8211", "Produits des cessions d'immobilisations"),
            c("8911", "Impots sur les benefices"));

    /** Compte de charge par defaut des categories de depense du parc. */
    public static final Map<String, String> CHARGES_PARC = Map.of(
            "CARBURANT", "6042", "ENTRETIEN", "6242", "PNEUS", "6242", "EXPLOITATION", "6181",
            "ADMINISTRATIF", "6047", "PERSONNEL", "6638", "AUTRE", CHARGES_DIVERSES, "CHARGE_GENERALE", CHARGES_DIVERSES);

    private static String[] c(String numero, String libelle) {
        return new String[]{numero, libelle};
    }
}
