package tg.parcauto.api.plateforme.installation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Licence d'une installation privee : client, modules et date de fin, signes
 * par l'editeur (Ed25519). Seule la cle publique est dans le code : le client
 * ne peut ni modifier sa licence ni en fabriquer une.
 * <p>
 * Le fichier, produit par outils/licences/generer-licence.mjs, porte des lignes
 * de commentaire (#) pour la lecture humaine et une ligne
 * {@code NOVA1.<contenu en base64url>.<signature en base64url>}.
 *
 * @param valableJusqu dernier jour d'utilisation normale ; nul : licence sans fin
 */
public record Licence(String numero, String client, Map<ModuleApplicatif, String> modules,
                      LocalDate emiseLe, LocalDate valableJusqu) {

    /** Cle publique de l'editeur (SPKI, base64), creee par outils/licences/creer-cles.mjs. */
    static final String CLE_PUBLIQUE = "MCowBQYDK2VwAyEACBQ1Vbq8kd69/idJsyxBN9q4XNpWmx61IX/LPXqfoZ4=";

    private static final String PREFIXE = "NOVA1.";

    public Licence {
        modules = Collections.unmodifiableMap(new EnumMap<>(modules));
    }

    /** Lit et verifie une licence ; une licence absente, retouchee ou mal formee est refusee. */
    public static Licence lire(String texte) {
        return lire(texte, CLE_PUBLIQUE);
    }

    static Licence lire(String texte, String clePublique) {
        String ligne = texte == null ? "" : texte.lines()
                .map(String::trim)
                .filter(l -> l.startsWith(PREFIXE))
                .findFirst()
                .orElse("");
        String[] parties = ligne.split("\\.");
        if (parties.length != 3) {
            throw new LicenceInvalide("licence absente ou mal formee");
        }
        String corps = parties[1];
        try {
            Signature verification = Signature.getInstance("Ed25519");
            verification.initVerify(cle(clePublique));
            verification.update(corps.getBytes(StandardCharsets.US_ASCII));
            if (!verification.verify(Base64.getUrlDecoder().decode(parties[2]))) {
                throw new LicenceInvalide("signature incorrecte : la licence a ete modifiee ou ne vient pas de l'editeur");
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new LicenceInvalide("signature illisible");
        }
        try {
            JsonNode json = new ObjectMapper().readTree(Base64.getUrlDecoder().decode(corps));
            Map<ModuleApplicatif, String> modules = new EnumMap<>(ModuleApplicatif.class);
            for (JsonNode m : json.path("modules")) {
                String[] module = m.asText().split(":", 2);
                ModuleApplicatif code = ModuleApplicatif.valueOf(module[0].trim().toUpperCase(Locale.ROOT));
                modules.put(code, module.length > 1 && !module[1].isBlank()
                        ? code.varianteValide(module[1].trim().toUpperCase(Locale.ROOT)) : null);
            }
            if (modules.isEmpty()) {
                throw new LicenceInvalide("aucun module");
            }
            String fin = json.path("valableJusqu").asText(null);
            return new Licence(json.path("numero").asText(), json.path("client").asText(), modules,
                    LocalDate.parse(json.path("emiseLe").asText()),
                    fin == null || fin.isBlank() || "null".equals(fin) ? null : LocalDate.parse(fin));
        } catch (LicenceInvalide e) {
            throw e;
        } catch (Exception e) {
            throw new LicenceInvalide("contenu illisible");
        }
    }

    private static PublicKey cle(String base64) throws GeneralSecurityException {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    /** Licence refusee : l'installation ne demarre pas. */
    public static class LicenceInvalide extends RuntimeException {
        public LicenceInvalide(String motif) {
            super("Licence Nova refusee : " + motif);
        }
    }
}
