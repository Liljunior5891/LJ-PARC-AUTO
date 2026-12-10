package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reglages propres a chaque type de question, en JSON :
 * <ul>
 *   <li>QCM_UNIQUE, QCM_MULTIPLE : {@code {"choix":[{"id","texte"}], "bonnes":["id"], "partiel":bool}} ;</li>
 *   <li>VRAI_FAUX : {@code {"bonne":true}} ;</li>
 *   <li>REPONSE_COURTE : {@code {"acceptees":["..."], "sensibleCasse":bool}} ;</li>
 *   <li>NUMERIQUE : {@code {"valeur":3.14, "tolerance":0.01, "unite":"cm"}} ;</li>
 *   <li>APPARIEMENT : {@code {"paires":[{"id","gauche","droite"}]}} ;</li>
 *   <li>ORDRE : {@code {"elements":[{"id","texte"}]}}, dans le bon ordre ;</li>
 *   <li>TEXTE_A_TROUS : {@code {"texte":"... [[1]] ...", "trous":[{"id","acceptees"}], "sensibleCasse":bool}} ;</li>
 *   <li>REDACTION : {@code {"motsMax":500}} ; FICHIER : {@code {"extensions":["pdf"]}}.</li>
 * </ul>
 * Cette classe valide ces reglages, en tire la version envoyee a l'eleve (sans
 * aucune bonne reponse), melange les choix et corrige les reponses.
 */
public final class ContenuQuestion {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory F = JsonNodeFactory.instance;
    private static final Pattern TROU = Pattern.compile("\\[\\[([A-Za-z0-9_-]{1,10})]]");
    private static final int MAX_ELEMENTS = 30;
    private static final int MAX_TEXTE = 2000;
    /** Image d'un choix en base64 : 200 000 caracteres, environ 150 Ko. */
    private static final int MAX_IMAGE = 200_000;
    private static final Pattern IMAGE = Pattern.compile("^data:image/(?:png|jpeg);base64,([A-Za-z0-9+/=]+)$");

    private ContenuQuestion() {
    }

    // ================================================================ validation

    /** Verifie et normalise les reglages ; rend le JSON a enregistrer. */
    public static String valider(TypeQuestion type, JsonNode d) {
        ObjectNode n = F.objectNode();
        JsonNode donnees = d == null || d.isNull() ? F.objectNode() : d;
        switch (type) {
            case QCM_UNIQUE, QCM_MULTIPLE -> {
                ArrayNode choix = choixAvecImages(donnees.get("choix"));
                Set<String> ids = ids(choix);
                ArrayNode bonnes = F.arrayNode();
                for (JsonNode b : tableau(donnees.get("bonnes"))) {
                    if (!ids.contains(b.asText())) {
                        throw new BusinessException("Une bonne reponse ne correspond a aucun choix");
                    }
                    bonnes.add(b.asText());
                }
                if (bonnes.isEmpty()) {
                    throw new BusinessException("Indiquez la bonne reponse");
                }
                if (type == TypeQuestion.QCM_UNIQUE && bonnes.size() != 1) {
                    throw new BusinessException("Une question a choix unique n'a qu'une bonne reponse");
                }
                n.set("choix", choix);
                n.set("bonnes", bonnes);
                n.put("partiel", donnees.path("partiel").asBoolean(false));
            }
            case VRAI_FAUX -> {
                if (!donnees.path("bonne").isBoolean()) {
                    throw new BusinessException("Indiquez si l'affirmation est vraie ou fausse");
                }
                n.put("bonne", donnees.get("bonne").asBoolean());
            }
            case REPONSE_COURTE -> {
                n.set("acceptees", textes(donnees.get("acceptees"), "Indiquez au moins une reponse acceptee"));
                n.put("sensibleCasse", donnees.path("sensibleCasse").asBoolean(false));
            }
            case NUMERIQUE -> {
                if (!donnees.path("valeur").isNumber()) {
                    throw new BusinessException("Indiquez la valeur attendue");
                }
                double tolerance = donnees.path("tolerance").asDouble(0);
                if (tolerance < 0) {
                    throw new BusinessException("La tolerance ne peut pas etre negative");
                }
                n.put("valeur", donnees.get("valeur").decimalValue());
                n.put("tolerance", BigDecimal.valueOf(tolerance));
                String unite = donnees.path("unite").asText("").trim();
                if (!unite.isEmpty()) {
                    n.put("unite", borne(unite, 20));
                }
            }
            case APPARIEMENT -> {
                ArrayNode paires = F.arrayNode();
                Set<String> vus = new HashSet<>();
                for (JsonNode p : tableau(donnees.get("paires"))) {
                    String id = identifiant(p.path("id").asText(""), vus);
                    String gauche = p.path("gauche").asText("").trim();
                    String droite = p.path("droite").asText("").trim();
                    if (gauche.isEmpty() || droite.isEmpty()) {
                        throw new BusinessException("Chaque paire a deux elements");
                    }
                    paires.add(F.objectNode().put("id", id).put("gauche", borne(gauche, MAX_TEXTE))
                            .put("droite", borne(droite, MAX_TEXTE)));
                }
                if (paires.size() < 2 || paires.size() > MAX_ELEMENTS) {
                    throw new BusinessException("Un appariement compte de 2 a " + MAX_ELEMENTS + " paires");
                }
                n.set("paires", paires);
            }
            case ORDRE -> n.set("elements", elements(donnees.get("elements"), "texte", "elements", 2));
            case TEXTE_A_TROUS -> {
                String texte = donnees.path("texte").asText("").trim();
                Matcher m = TROU.matcher(texte);
                List<String> trousTexte = new ArrayList<>();
                while (m.find()) {
                    trousTexte.add(m.group(1));
                }
                if (trousTexte.isEmpty()) {
                    throw new BusinessException("Marquez au moins un trou dans le texte, par exemple [[1]]");
                }
                Map<String, JsonNode> trous = new LinkedHashMap<>();
                for (JsonNode t : tableau(donnees.get("trous"))) {
                    trous.put(t.path("id").asText(""), t);
                }
                ArrayNode sortie = F.arrayNode();
                for (String id : trousTexte) {
                    JsonNode t = trous.get(id);
                    if (t == null) {
                        throw new BusinessException("Indiquez la reponse du trou [[" + id + "]]");
                    }
                    sortie.add(F.objectNode().put("id", id)
                            .set("acceptees", textes(t.get("acceptees"), "Indiquez la reponse du trou [[" + id + "]]")));
                }
                n.put("texte", borne(texte, 10_000));
                n.set("trous", sortie);
                n.put("sensibleCasse", donnees.path("sensibleCasse").asBoolean(false));
            }
            case REDACTION -> {
                int mots = donnees.path("motsMax").asInt(0);
                if (mots < 0 || mots > 20_000) {
                    throw new BusinessException("Nombre de mots maximum invalide");
                }
                if (mots > 0) {
                    n.put("motsMax", mots);
                }
            }
            case FICHIER -> {
                ArrayNode ext = F.arrayNode();
                for (JsonNode e : tableau(donnees.get("extensions"))) {
                    String x = e.asText("").trim().toLowerCase(Locale.ROOT).replace(".", "");
                    if (!x.matches("[a-z0-9]{1,5}")) {
                        throw new BusinessException("Extension invalide : " + e.asText());
                    }
                    ext.add(x);
                }
                n.set("extensions", ext);
            }
        }
        return ecrire(n);
    }

    // ================================================================ version eleve

    /** Elements a melanger pour cette question (choix, colonne de droite, etapes) ; vide sinon. */
    public static List<String> aMelanger(TypeQuestion type, JsonNode d) {
        return switch (type) {
            case QCM_UNIQUE, QCM_MULTIPLE -> new ArrayList<>(ids(tableau(d.get("choix"))));
            case APPARIEMENT -> new ArrayList<>(ids(tableau(d.get("paires"))));
            case ORDRE -> new ArrayList<>(ids(tableau(d.get("elements"))));
            default -> List.of();
        };
    }

    /**
     * Ordre des elements vu par l'eleve. Une question a remettre en ordre est
     * toujours melangee (sinon la reponse serait donnee), meme si l'examen ne
     * melange pas les reponses.
     */
    public static List<String> ordre(TypeQuestion type, JsonNode d, boolean melanger, Random hasard) {
        List<String> ids = aMelanger(type, d);
        if (ids.size() > 1 && (melanger || type == TypeQuestion.ORDRE || type == TypeQuestion.APPARIEMENT)) {
            List<String> original = List.copyOf(ids);
            for (int essai = 0; essai < 5; essai++) {
                Collections.shuffle(ids, hasard);
                if (!ids.equals(original) || type != TypeQuestion.ORDRE) {
                    break;
                }
            }
        }
        return ids;
    }

    /** Ce que voit l'eleve : les elements dans son ordre, sans aucune bonne reponse. */
    public static ObjectNode pourEleve(TypeQuestion type, JsonNode d, List<String> ordre) {
        ObjectNode n = F.objectNode();
        switch (type) {
            case QCM_UNIQUE, QCM_MULTIPLE -> {
                n.set("choix", rangees(tableau(d.get("choix")), ordre, "texte"));
                n.put("nombreBonnes", tableau(d.get("bonnes")).size());
            }
            case NUMERIQUE -> {
                if (d.hasNonNull("unite")) {
                    n.put("unite", d.get("unite").asText());
                }
            }
            case APPARIEMENT -> {
                ArrayNode gauche = F.arrayNode();
                tableau(d.get("paires")).forEach(p -> gauche.add(F.objectNode().put("id", p.get("id").asText())
                        .put("texte", p.get("gauche").asText())));
                n.set("gauche", gauche);
                n.set("droite", rangees(tableau(d.get("paires")), ordre, "droite"));
            }
            case ORDRE -> n.set("elements", rangees(tableau(d.get("elements")), ordre, "texte"));
            case TEXTE_A_TROUS -> {
                n.put("texte", d.path("texte").asText());
                ArrayNode trous = F.arrayNode();
                tableau(d.get("trous")).forEach(t -> trous.add(t.get("id").asText()));
                n.set("trous", trous);
            }
            case REDACTION -> {
                if (d.has("motsMax")) {
                    n.put("motsMax", d.get("motsMax").asInt());
                }
            }
            case FICHIER -> {
                ArrayNode ext = F.arrayNode();
                tableau(d.get("extensions")).forEach(x -> ext.add(x.asText()));
                n.set("extensions", ext);
            }
            default -> {
                // Vrai/faux et reponse courte : rien d'autre que l'enonce.
            }
        }
        return n;
    }

    // ================================================================ correction

    /**
     * Points obtenus ; nul pour une question corrigee a la main. Une reponse
     * absente ou mal formee vaut zero.
     */
    public static BigDecimal corriger(TypeQuestion type, JsonNode d, JsonNode r, BigDecimal points) {
        if (!type.isAutomatique()) {
            return null;
        }
        if (r == null || r.isNull() || r.isMissingNode()) {
            return BigDecimal.ZERO;
        }
        double part = switch (type) {
            case QCM_UNIQUE -> tableau(d.get("bonnes")).get(0).asText().equals(texteDe(r)) ? 1 : 0;
            case QCM_MULTIPLE -> qcmMultiple(d, r);
            case VRAI_FAUX -> r.isBoolean() && r.asBoolean() == d.get("bonne").asBoolean() ? 1 : 0;
            case REPONSE_COURTE -> accepte(d.get("acceptees"), texteDe(r), d.path("sensibleCasse").asBoolean()) ? 1 : 0;
            case NUMERIQUE -> numerique(d, r);
            case APPARIEMENT -> {
                List<JsonNode> paires = tableau(d.get("paires"));
                long justes = paires.stream()
                        .filter(p -> p.get("id").asText().equals(r.path(p.get("id").asText()).asText(null)))
                        .count();
                yield paires.isEmpty() ? 0 : (double) justes / paires.size();
            }
            case ORDRE -> {
                List<String> attendu = new ArrayList<>(ids(tableau(d.get("elements"))));
                List<String> donne = new ArrayList<>();
                tableau(r).forEach(x -> donne.add(x.asText()));
                yield attendu.equals(donne) ? 1 : 0;
            }
            case TEXTE_A_TROUS -> {
                List<JsonNode> trous = tableau(d.get("trous"));
                boolean casse = d.path("sensibleCasse").asBoolean();
                long justes = trous.stream()
                        .filter(t -> accepte(t.get("acceptees"), r.path(t.get("id").asText()).asText(null), casse))
                        .count();
                yield trous.isEmpty() ? 0 : (double) justes / trous.size();
            }
            default -> 0;
        };
        return points.multiply(BigDecimal.valueOf(part)).setScale(2, RoundingMode.HALF_UP);
    }

    private static double qcmMultiple(JsonNode d, JsonNode r) {
        Set<String> bonnes = new HashSet<>();
        tableau(d.get("bonnes")).forEach(b -> bonnes.add(b.asText()));
        Set<String> donnees = new HashSet<>();
        tableau(r).forEach(x -> donnees.add(x.asText()));
        if (!d.path("partiel").asBoolean()) {
            return bonnes.equals(donnees) ? 1 : 0;
        }
        // Partiel : une bonne case cochee rapporte, une mauvaise retire autant ; jamais en dessous de zero.
        long justes = donnees.stream().filter(bonnes::contains).count();
        long fausses = donnees.size() - justes;
        return Math.max(0, (double) (justes - fausses) / bonnes.size());
    }

    private static double numerique(JsonNode d, JsonNode r) {
        try {
            BigDecimal donne = new BigDecimal(texteDe(r).trim().replace(',', '.').replace(" ", ""));
            BigDecimal ecart = donne.subtract(d.get("valeur").decimalValue()).abs();
            return ecart.compareTo(d.path("tolerance").decimalValue()) <= 0 ? 1 : 0;
        } catch (NumberFormatException | NullPointerException e) {
            return 0;
        }
    }

    private static boolean accepte(JsonNode acceptees, String donne, boolean sensibleCasse) {
        if (donne == null) {
            return false;
        }
        String d = normaliser(donne, sensibleCasse);
        for (JsonNode a : tableau(acceptees)) {
            if (normaliser(a.asText(), sensibleCasse).equals(d)) {
                return true;
            }
        }
        return false;
    }

    /** Espaces resserres ; sans distinction de casse, les accents ne comptent pas non plus. */
    static String normaliser(String s, boolean sensibleCasse) {
        String t = s.trim().replaceAll("\\s+", " ");
        if (sensibleCasse) {
            return t;
        }
        return Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    // ================================================================ outils

    public static JsonNode lire(String json) {
        if (json == null || json.isBlank()) {
            return F.objectNode();
        }
        try {
            return JSON.readTree(json);
        } catch (JsonProcessingException e) {
            throw new BusinessException("Donnees de question illisibles");
        }
    }

    public static String ecrire(Object valeur) {
        try {
            return JSON.writeValueAsString(valeur);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<String> listeDe(JsonNode n) {
        List<String> l = new ArrayList<>();
        tableau(n).forEach(x -> l.add(x.asText()));
        return l;
    }

    private static String texteDe(JsonNode r) {
        return r.isValueNode() ? r.asText() : r.toString();
    }

    private static List<JsonNode> tableau(JsonNode n) {
        List<JsonNode> l = new ArrayList<>();
        if (n != null && n.isArray()) {
            n.forEach(l::add);
        }
        return l;
    }

    private static Set<String> ids(Iterable<JsonNode> elements) {
        Set<String> ids = new java.util.LinkedHashSet<>();
        elements.forEach(e -> ids.add(e.path("id").asText()));
        return ids;
    }

    private static ArrayNode rangees(List<JsonNode> elements, List<String> ordre, String champ) {
        Map<String, JsonNode> parId = new LinkedHashMap<>();
        elements.forEach(e -> parId.put(e.get("id").asText(), e));
        List<String> ids = ordre == null || ordre.size() != parId.size() || !parId.keySet().containsAll(ordre)
                ? new ArrayList<>(parId.keySet()) : ordre;
        ArrayNode sortie = F.arrayNode();
        ids.forEach(id -> {
            ObjectNode o = F.objectNode().put("id", id).put("texte", parId.get(id).path(champ).asText());
            if (parId.get(id).hasNonNull("image")) {
                o.put("image", parId.get(id).get("image").asText());
                // Lettre dans l'ordre du prof : la meme dans l'examen, le resultat et le PDF, meme si les choix sont melanges.
                o.put("lettre", String.valueOf((char) ('A' + new ArrayList<>(parId.keySet()).indexOf(id))));
            }
            sortie.add(o);
        });
        return sortie;
    }

    /** Choix d'un QCM : un texte, une image (data URL PNG ou JPEG reduite par le navigateur), ou les deux. */
    private static ArrayNode choixAvecImages(JsonNode source) {
        ArrayNode sortie = F.arrayNode();
        Set<String> vus = new HashSet<>();
        for (JsonNode e : tableau(source)) {
            String texte = e.path("texte").asText("").trim();
            String image = e.path("image").asText("").trim();
            if (texte.isEmpty() && image.isEmpty()) {
                throw new BusinessException("Un des choix est vide : saisissez un texte ou ajoutez une image");
            }
            ObjectNode o = F.objectNode().put("id", identifiant(e.path("id").asText(""), vus)).put("texte", borne(texte, MAX_TEXTE));
            if (!image.isEmpty()) {
                o.put("image", verifierImage(image));
            }
            sortie.add(o);
        }
        if (sortie.size() < 2 || sortie.size() > MAX_ELEMENTS) {
            throw new BusinessException("Il faut de 2 a " + MAX_ELEMENTS + " choix");
        }
        return sortie;
    }

    private static String verifierImage(String image) {
        if (image.length() > MAX_IMAGE) {
            throw new BusinessException("Image d'un choix trop lourde : 150 Ko au plus");
        }
        java.util.regex.Matcher m = IMAGE.matcher(image);
        if (!m.matches()) {
            throw new BusinessException("Image d'un choix : PNG ou JPEG attendu");
        }
        try {
            tg.parcauto.api.common.ImageSure.lire(java.util.Base64.getDecoder().decode(m.group(1)), "Image d'un choix");
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Image d'un choix illisible");
        }
        return image;
    }

    private static ArrayNode elements(JsonNode source, String champ, String nom, int minimum) {
        ArrayNode sortie = F.arrayNode();
        Set<String> vus = new HashSet<>();
        for (JsonNode e : tableau(source)) {
            String texte = e.path(champ).asText("").trim();
            if (texte.isEmpty()) {
                throw new BusinessException("Un des " + nom + " est vide");
            }
            sortie.add(F.objectNode().put("id", identifiant(e.path("id").asText(""), vus)).put(champ, borne(texte, MAX_TEXTE)));
        }
        if (sortie.size() < minimum || sortie.size() > MAX_ELEMENTS) {
            throw new BusinessException("Il faut de " + minimum + " a " + MAX_ELEMENTS + " " + nom);
        }
        return sortie;
    }

    private static String identifiant(String id, Set<String> vus) {
        String propre = id.trim();
        if (!propre.matches("[A-Za-z0-9_-]{1,10}") || !vus.add(propre)) {
            throw new BusinessException("Identifiant d'element invalide ou en double : " + id);
        }
        return propre;
    }

    private static ArrayNode textes(JsonNode source, String siVide) {
        ArrayNode sortie = F.arrayNode();
        for (JsonNode t : tableau(source)) {
            String s = t.asText("").trim();
            if (!s.isEmpty()) {
                sortie.add(borne(s, 500));
            }
        }
        if (sortie.isEmpty()) {
            throw new BusinessException(siVide);
        }
        return sortie;
    }

    private static String borne(String s, int max) {
        if (s.length() > max) {
            throw new BusinessException("Texte trop long (" + max + " caracteres au plus)");
        }
        return s;
    }
}
