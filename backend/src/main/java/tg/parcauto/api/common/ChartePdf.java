package tg.parcauto.api.common;

import java.awt.Color;

/**
 * Couleurs des documents remis aux clients (factures, devis, bons, contrats),
 * tirees de la charte de Nova, selon le modele de facture choisi par l'entreprise.
 * <ul>
 *   <li>CLASSIQUE : bleu de l'application et anthracite (bandeaux arrondis) ;</li>
 *   <li>MODERNE : bandeau anthracite plein, bleu du logo Nova pour le nom, les entetes de
 *       tableau et le total, barre aux quatre couleurs du logo sous le bandeau.</li>
 * </ul>
 * Le modele est retenu pour le document en cours de composition : le decor de page
 * ({@code FacturePdfService.decorPage}) le fixe avant que le contenu ne soit compose,
 * les generateurs lisent ensuite les couleurs ici. Chaque document refixe le modele
 * a son ouverture : une valeur laissee par un document precedent n'est jamais lue.
 */
public final class ChartePdf {

    /** Modeles de facture proposes aux entreprises. */
    public enum Modele {
        CLASSIQUE, MODERNE;

        public static Modele de(String valeur) {
            return "MODERNE".equals(valeur) ? MODERNE : CLASSIQUE;
        }
    }

    /** Bleu de l'application (menu, boutons). */
    public static final Color BLEU = new Color(31, 111, 209);
    /** Anthracite des bandeaux et des titres. */
    public static final Color SOMBRE = new Color(34, 39, 46);
    /** Couleurs de la barre du logo Nova. */
    public static final Color JAUNE = new Color(255, 227, 113);
    public static final Color VERT = new Color(126, 217, 87);
    public static final Color BLEU_LOGO = new Color(82, 113, 255);
    public static final Color ROUGE_LOGO = new Color(255, 87, 87);
    /** Gris clair des lignes alternees du modele Moderne. */
    public static final Color ZEBRE = new Color(241, 242, 245);

    /**
     * Les documents s'impriment plus gros que la police de base des rapports :
     * lisibles a bout de bras, et encore nets une fois reduits en A5.
     */
    public static final float AGRANDISSEMENT = 2.5f;

    private static final ThreadLocal<Modele> COURANT = ThreadLocal.withInitial(() -> Modele.CLASSIQUE);

    private ChartePdf() {
    }

    /** Modele du document en cours de composition. */
    public static void utiliser(Modele modele) {
        COURANT.set(modele == null ? Modele.CLASSIQUE : modele);
    }

    public static Modele modele() {
        return COURANT.get();
    }

    public static boolean moderne() {
        return COURANT.get() == Modele.MODERNE;
    }

    /** Fond des entetes de tableau. */
    public static Color accent() {
        return moderne() ? BLEU_LOGO : BLEU;
    }

    /** Texte pose sur le fond des entetes de tableau. */
    public static Color texteAccent() {
        return Color.WHITE;
    }

    /** Petits titres de rubrique (« Facture a », « Conditions »...). */
    public static Color titre() {
        return moderne() ? SOMBRE : BLEU;
    }

    /** Fond de la ligne du total a payer. */
    public static Color fondTotal() {
        return moderne() ? BLEU_LOGO : BLEU;
    }

    /** Texte de la ligne du total a payer. */
    public static Color texteTotal() {
        return Color.WHITE;
    }
}
