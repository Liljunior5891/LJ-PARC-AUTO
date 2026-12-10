package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Met en mots la reponse d'un eleve et la reponse attendue, quel que soit le
 * type de question : pour le correcteur, et pour l'eleve une fois les notes publiees.
 */
public final class RenduReponse {

    private RenduReponse() {
    }

    /** Reponse de l'eleve, lisible ; nul s'il n'a rien repondu. */
    public static String eleve(TypeQuestion type, JsonNode d, JsonNode r, String fichierNom) {
        if (type == TypeQuestion.FICHIER) {
            return fichierNom == null ? null : "Fichier remis : " + fichierNom;
        }
        if (r == null || r.isNull() || r.isMissingNode()) {
            return null;
        }
        return switch (type) {
            case QCM_UNIQUE -> texteChoix(d.get("choix"), r.asText());
            case QCM_MULTIPLE -> {
                List<String> l = new ArrayList<>();
                tableau(r).forEach(x -> l.add(texteChoix(d.get("choix"), x.asText())));
                yield l.isEmpty() ? null : String.join(" ; ", l);
            }
            case VRAI_FAUX -> r.isBoolean() ? (r.asBoolean() ? "Vrai" : "Faux") : null;
            case REPONSE_COURTE, REDACTION -> blancANul(r.isValueNode() ? r.asText() : r.toString());
            case NUMERIQUE -> {
                String v = blancANul(r.asText());
                yield v == null ? null : v + (d.hasNonNull("unite") ? " " + d.get("unite").asText() : "");
            }
            case APPARIEMENT -> {
                Map<String, String> droite = parId(d.get("paires"), "droite");
                List<String> l = new ArrayList<>();
                tableau(d.get("paires")).forEach(p -> {
                    String choisi = r.path(p.get("id").asText()).asText(null);
                    l.add(p.get("gauche").asText() + " → " + (choisi == null ? "—" : droite.getOrDefault(choisi, "?")));
                });
                yield String.join(" ; ", l);
            }
            case ORDRE -> {
                Map<String, String> textes = parId(d.get("elements"), "texte");
                List<String> l = new ArrayList<>();
                tableau(r).forEach(x -> l.add(textes.getOrDefault(x.asText(), "?")));
                yield l.isEmpty() ? null : String.join(" → ", l);
            }
            case TEXTE_A_TROUS -> {
                List<String> l = new ArrayList<>();
                tableau(d.get("trous")).forEach(t -> {
                    String id = t.get("id").asText();
                    String v = r.path(id).asText("");
                    l.add("[" + id + "] " + (v.isBlank() ? "—" : v));
                });
                yield String.join(" ; ", l);
            }
            default -> r.toString();
        };
    }

    /** Reponse attendue ; nul pour une redaction ou un fichier (le correcteur juge). */
    public static String attendue(TypeQuestion type, JsonNode d) {
        return switch (type) {
            case QCM_UNIQUE, QCM_MULTIPLE -> {
                List<String> l = new ArrayList<>();
                tableau(d.get("bonnes")).forEach(b -> l.add(texteChoix(d.get("choix"), b.asText())));
                yield String.join(" ; ", l);
            }
            case VRAI_FAUX -> d.path("bonne").asBoolean() ? "Vrai" : "Faux";
            case REPONSE_COURTE -> String.join(" ou ", textes(d.get("acceptees")));
            case NUMERIQUE -> {
                String v = d.path("valeur").asText();
                String tol = d.path("tolerance").decimalValue().signum() > 0 ? " (± " + d.get("tolerance").asText() + ")" : "";
                yield v + (d.hasNonNull("unite") ? " " + d.get("unite").asText() : "") + tol;
            }
            case APPARIEMENT -> {
                List<String> l = new ArrayList<>();
                tableau(d.get("paires")).forEach(p -> l.add(p.get("gauche").asText() + " → " + p.get("droite").asText()));
                yield String.join(" ; ", l);
            }
            case ORDRE -> String.join(" → ", parId(d.get("elements"), "texte").values());
            case TEXTE_A_TROUS -> {
                List<String> l = new ArrayList<>();
                tableau(d.get("trous")).forEach(t -> l.add("[" + t.get("id").asText() + "] "
                        + String.join(" ou ", textes(t.get("acceptees")))));
                yield String.join(" ; ", l);
            }
            default -> null;
        };
    }

    private static String texteChoix(JsonNode choix, String id) {
        Map<String, String> textes = parId(choix, "texte");
        if (!textes.containsKey(id)) {
            return "?";
        }
        // Choix fait d'une image seule : son rang (A, B, C...) dans l'ordre du prof.
        return textes.get(id).isBlank() ? "Image " + (char) ('A' + new ArrayList<>(textes.keySet()).indexOf(id)) : textes.get(id);
    }

    private static Map<String, String> parId(JsonNode elements, String champ) {
        Map<String, String> m = new LinkedHashMap<>();
        tableau(elements).forEach(e -> m.put(e.path("id").asText(), e.path(champ).asText()));
        return m;
    }

    private static List<String> textes(JsonNode n) {
        List<String> l = new ArrayList<>();
        tableau(n).forEach(x -> l.add(x.asText()));
        return l;
    }

    private static List<JsonNode> tableau(JsonNode n) {
        List<JsonNode> l = new ArrayList<>();
        if (n != null && n.isArray()) {
            n.forEach(l::add);
        }
        return l;
    }

    private static String blancANul(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
