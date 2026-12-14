package tg.parcauto.api.common;

import org.springframework.dao.DataIntegrityViolationException;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Refus de la base de donnees (doublon, element encore utilise, champ obligatoire, texte trop long...)
 * traduit en une phrase qui dit a l'utilisateur quoi corriger.
 */
final class ContraintesBase {

    private ContraintesBase() {
    }

    private static final Pattern CLE = Pattern.compile("Key \\((.+)\\)=\\((.*)\\) (already exists|is still referenced from table \"(\\w+)\"|is not present in table \"(\\w+)\")");
    private static final Pattern COLONNE = Pattern.compile("null value in column \"(\\w+)\"");
    private static final Pattern REGLE = Pattern.compile("violates check constraint \"(\\w+)\"");
    private static final Pattern LONGUEUR = Pattern.compile("character varying\\((\\d+)\\)");

    static String message(DataIntegrityViolationException ex) {
        Throwable cause = ex.getMostSpecificCause();
        // Le pilote PostgreSQL n'est present qu'a l'execution : on lit l'etat SQL et le texte du message.
        String etat = cause instanceof java.sql.SQLException s ? s.getSQLState() : null;
        String texte = String.valueOf(cause.getMessage());
        String detail = texte;
        if (etat == null) {
            return "Enregistrement refusé : une valeur est en double ou un élément lié n'existe plus. Rechargez la page puis vérifiez le formulaire.";
        }
        Matcher cle = CLE.matcher(detail);
        switch (etat) {
            case "23505": // doublon
                if (cle.find()) {
                    String champs = champsVisibles(cle.group(1));
                    String valeurs = valeursVisibles(cle.group(1), cle.group(2));
                    if (!champs.isEmpty()) {
                        return "« " + champs + " » : la valeur « " + valeurs + " » existe déjà. Choisissez-en une autre"
                                + " ou modifiez l'élément existant.";
                    }
                }
                return "Cet élément existe déjà : une des valeurs saisies est en double. Modifiez-la ou reprenez l'élément existant.";
            case "23503": // element lie
                if (cle.find() && cle.group(4) != null) {
                    return "Suppression impossible : cet élément est encore utilisé dans « "
                            + MessagesErreur.motsBase(cle.group(4)) + " ». Désactivez-le plutôt que de le supprimer.";
                }
                if (cle.find(0) && cle.group(5) != null) {
                    return "« " + champsVisibles(cle.group(1)) + " » : l'élément choisi n'existe plus."
                            + " Rechargez la page puis choisissez-en un autre.";
                }
                return "Un élément lié n'existe plus ou est encore utilisé : rechargez la page puis recommencez.";
            case "23502": // champ obligatoire
                Matcher c = COLONNE.matcher(texte);
                String colonne = c.find() ? c.group(1) : null;
                return colonne == null ? "Un champ obligatoire est vide : complétez le formulaire."
                        : "« " + MessagesErreur.motsBase(colonne) + " » est obligatoire : remplissez ce champ.";
            case "23514": // regle de controle
                Matcher r = REGLE.matcher(texte);
                String regle = r.find() ? r.group(1) : null;
                return "Valeur refusée" + (regle == null ? "" : " par la règle « " + MessagesErreur.motsBase(
                        regle.replaceFirst("^(ck|chk)_", "")) + " »")
                        + " : vérifiez les montants, quantités et dates saisis.";
            case "22001": // texte trop long
                Matcher longueur = LONGUEUR.matcher(texte);
                return longueur.find() ? "Un texte dépasse " + longueur.group(1) + " caractères : raccourcissez-le."
                        : "Un texte est trop long : raccourcissez-le.";
            case "22003": // nombre trop grand pour la colonne
                return "Un nombre est trop grand pour être enregistré : vérifiez les montants et quantités saisis.";
            default:
                return "Enregistrement refusé par la base de données : vérifiez les valeurs saisies puis recommencez.";
        }
    }

    /** Colonnes de la cle sans l'entreprise (toujours presente, jamais en cause pour l'utilisateur). */
    private static String champsVisibles(String colonnes) {
        List<String> noms = new ArrayList<>();
        for (String c : colonnes.split(",\\s*")) {
            // lower((email)::text) -> email
            String nom = c.replaceAll("^.*?\\(+", "").replaceAll("\\).*$", "").replaceAll("::\\w+", "").trim();
            if (!nom.equals("entreprise_id") && !nom.isEmpty()) {
                noms.add(MessagesErreur.motsBase(nom));
            }
        }
        return String.join(", ", noms);
    }

    private static String valeursVisibles(String colonnes, String valeurs) {
        String[] c = colonnes.split(",\\s*");
        String[] v = valeurs.split(",\\s*");
        List<String> gardees = new ArrayList<>();
        for (int i = 0; i < v.length; i++) {
            if (i >= c.length || !c[i].contains("entreprise_id")) {
                gardees.add(v[i]);
            }
        }
        return String.join(", ", gardees);
    }
}
