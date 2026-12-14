package tg.parcauto.api.common;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.metadata.ConstraintDescriptor;

import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Messages d'erreur lisibles par l'utilisateur : le champ en cause, en francais,
 * et ce qu'il faut y corriger. Utilise par {@link GlobalExceptionHandler}.
 */
public final class MessagesErreur {

    private MessagesErreur() {
    }

    /** Mots des noms techniques remis en francais correct. */
    private static final Map<String, String> MOTS = Map.ofEntries(
            Map.entry("categorie", "catégorie"), Map.entry("categories", "catégories"),
            Map.entry("telephone", "téléphone"), Map.entry("numero", "numéro"),
            Map.entry("quantite", "quantité"), Map.entry("quantites", "quantités"),
            Map.entry("unite", "unité"), Map.entry("unites", "unités"), Map.entry("societe", "société"),
            Map.entry("cout", "coût"), Map.entry("debut", "début"), Map.entry("entree", "entrée"),
            Map.entry("echeance", "échéance"), Map.entry("echeances", "échéances"),
            Map.entry("operation", "opération"), Map.entry("reseau", "réseau"),
            Map.entry("reference", "référence"), Map.entry("periode", "période"),
            Map.entry("duree", "durée"), Map.entry("depense", "dépense"), Map.entry("depenses", "dépenses"),
            Map.entry("vehicule", "véhicule"), Map.entry("immatriculation", "immatriculation"),
            Map.entry("prenom", "prénom"), Map.entry("adresse", "adresse"), Map.entry("modele", "modèle"),
            Map.entry("montant", "montant"), Map.entry("libelle", "libellé"), Map.entry("delai", "délai"),
            Map.entry("annee", "année"), Map.entry("kilometrage", "kilométrage"), Map.entry("frequence", "fréquence"),
            Map.entry("especes", "espèces"), Map.entry("remise", "remise"), Map.entry("tresorerie", "trésorerie"),
            Map.entry("ecart", "écart"), Map.entry("tolere", "toléré"), Map.entry("caractere", "caractère"),
            Map.entry("matiere", "matière"), Map.entry("eleve", "élève"), Map.entry("eleves", "élèves"),
            Map.entry("epreuve", "épreuve"), Map.entry("reponse", "réponse"), Map.entry("reponses", "réponses"),
            Map.entry("ecole", "école"), Map.entry("etablissement", "établissement"), Map.entry("donnees", "données"),
            Map.entry("cle", "clé"), Map.entry("mdp", "mot de passe"), Map.entry("email", "e-mail"),
            Map.entry("pct", "%"), Map.entry("pourcent", "(%)"), Map.entry("nb", "nombre de"));

    /** Expressions completes remises en francais correct, apres la traduction mot a mot. */
    private static final Map<String, String> EXPRESSIONS = Map.of(
            "prix achat", "prix d'achat", "prix vente", "prix de vente", "code barres", "code-barres",
            "date naissance", "date de naissance", "seuil alerte", "seuil d'alerte");

    /** Nom lisible d'un champ : {@code lignes[2].prixAchat} devient « Ligne 3 : prix d'achat ». */
    public static String libelleChamp(String chemin) {
        if (chemin == null || chemin.isBlank()) {
            return "Un champ";
        }
        String[] segments = chemin.split("\\.");
        StringBuilder libelle = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            Matcher indice = Pattern.compile("^(.*)\\[(\\d+)]$").matcher(segments[i]);
            boolean dernier = i == segments.length - 1;
            if (indice.matches()) {
                // Une liste : « Ligne 3 » plutot que lignes[2].
                String liste = mots(indice.group(1));
                String unite = liste.endsWith("s") ? liste.substring(0, liste.length() - 1) : liste;
                libelle.append(majuscule(unite)).append(' ').append(Integer.parseInt(indice.group(2)) + 1);
                libelle.append(dernier ? "" : " : ");
            } else if (dernier) {
                libelle.append(libelle.isEmpty() ? majuscule(mots(segments[i])) : mots(segments[i]));
            }
        }
        return libelle.toString();
    }

    /** Ce qui ne va pas dans une valeur refusee par une contrainte de validation. */
    public static String probleme(ConstraintViolation<?> violation) {
        String gabarit = violation.getMessageTemplate();
        // Message ecrit dans le code (deja en francais) : on le garde tel quel.
        if (gabarit != null && !gabarit.startsWith("{jakarta.validation.") && !gabarit.startsWith("{org.hibernate.")) {
            return violation.getMessage();
        }
        ConstraintDescriptor<?> d = violation.getConstraintDescriptor();
        Map<String, Object> a = d.getAttributes();
        String type = d.getAnnotation().annotationType().getSimpleName();
        Object valeur = violation.getInvalidValue();
        return switch (type) {
            case "NotNull", "NotBlank", "NotEmpty" -> valeur instanceof java.util.Collection<?>
                    ? "ajoutez au moins un élément" : "obligatoire, à remplir";
            case "Size", "Length" -> taille(a, valeur);
            case "Positive" -> "doit être supérieur à 0";
            case "PositiveOrZero" -> "ne peut pas être négatif";
            case "Negative" -> "doit être inférieur à 0";
            case "NegativeOrZero" -> "ne peut pas être positif";
            case "Min" -> "doit valoir au moins " + a.get("value");
            case "Max" -> "doit valoir au plus " + a.get("value");
            case "DecimalMin" -> "doit valoir au moins " + a.get("value");
            case "DecimalMax" -> "doit valoir au plus " + a.get("value");
            case "Digits" -> "au plus " + a.get("integer") + " chiffres avant la virgule et "
                    + a.get("fraction") + " après";
            case "Email" -> "adresse e-mail non valide (exemple : nom@domaine.com)";
            case "Pattern" -> "format non valide";
            case "Past" -> "doit être une date passée";
            case "PastOrPresent" -> "ne peut pas être dans le futur";
            case "Future" -> "doit être une date à venir";
            case "FutureOrPresent" -> "ne peut pas être dans le passé";
            case "AssertTrue" -> "doit être coché";
            default -> violation.getMessage();
        };
    }

    private static String taille(Map<String, Object> a, Object valeur) {
        int min = ((Number) a.getOrDefault("min", 0)).intValue();
        int max = ((Number) a.getOrDefault("max", Integer.MAX_VALUE)).intValue();
        boolean liste = valeur instanceof java.util.Collection<?> || valeur instanceof Map<?, ?>;
        String quoi = liste ? " éléments" : " caractères";
        int actuel = valeur instanceof CharSequence s ? s.length()
                : valeur instanceof java.util.Collection<?> c ? c.size() : -1;
        String detail = actuel >= 0 ? " (actuellement " + actuel + ")" : "";
        if (max != Integer.MAX_VALUE && (actuel < 0 || actuel > max)) {
            return "au plus " + max + quoi + detail;
        }
        return "au moins " + min + quoi + detail;
    }

    /** Message pour une valeur que le serveur n'a pas pu lire (texte a la place d'un nombre, date mal ecrite...). */
    public static String valeurIllisible(Throwable cause) {
        if (cause instanceof JsonMappingException jme && !jme.getPath().isEmpty()) {
            String champ = libelleChamp(chemin(jme));
            Class<?> cible = jme instanceof MismatchedInputException mie ? mie.getTargetType() : null;
            String detail = jme.getOriginalMessage() == null ? "" : jme.getOriginalMessage();
            if (detail.contains("hors des bornes")) {
                return champ + " : nombre trop grand (15 chiffres au maximum avant la virgule).";
            }
            if (detail.contains("trop long")) {
                return champ + " : nombre trop long, saisissez-le sans espaces ni symboles.";
            }
            return champ + " : " + attendu(cible) + ".";
        }
        return "Les données envoyées sont illisibles : rechargez la page puis recommencez.";
    }

    private static String chemin(JsonMappingException e) {
        return e.getPath().stream()
                .map(r -> r.getFieldName() != null ? r.getFieldName() : "[" + r.getIndex() + "]")
                .collect(Collectors.joining(".")).replace(".[", "[");
    }

    /** Ce que le champ attend, d'apres son type. */
    public static String attendu(Class<?> cible) {
        if (cible == null) {
            return "valeur non valide";
        }
        if (Number.class.isAssignableFrom(cible) || BigDecimal.class.equals(cible) || cible.isPrimitive()
                && cible != boolean.class) {
            return "nombre attendu (chiffres seulement, virgule ou point pour les décimales)";
        }
        if (Temporal.class.isAssignableFrom(cible)) {
            return "date ou heure non valide, choisissez-la dans le calendrier";
        }
        if (cible == Boolean.class || cible == boolean.class) {
            return "choisissez oui ou non";
        }
        if (cible.isEnum()) {
            return "choix non reconnu, choisissez une valeur de la liste";
        }
        return "valeur non valide";
    }

    /** Nom de colonne ou de table de la base mis en mots : {@code pdv_ligne_vente} devient « ligne vente ». */
    public static String motsBase(String nom) {
        String sansPrefixe = nom.replaceFirst("^(pdv|agc|mkt|exa|abo|notif|pres)_", "");
        return mots(sansPrefixe.replace('_', ' ').replaceAll(" id$", ""));
    }

    /** {@code prixAchat} ou {@code prix_achat} devient « prix d'achat ». */
    static String mots(String technique) {
        String espace = technique.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').toLowerCase().trim();
        if (espace.endsWith(" id") && espace.length() > 3) {
            espace = espace.substring(0, espace.length() - 3);
        }
        if (espace.endsWith(" ids") && espace.length() > 4) {
            espace = espace.substring(0, espace.length() - 4) + "s";
        }
        String traduit = java.util.Arrays.stream(espace.split(" "))
                .map(m -> MOTS.getOrDefault(m, m))
                .collect(Collectors.joining(" "));
        for (Map.Entry<String, String> e : EXPRESSIONS.entrySet()) {
            traduit = traduit.replace(e.getKey(), e.getValue());
        }
        return traduit;
    }

    private static String majuscule(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
