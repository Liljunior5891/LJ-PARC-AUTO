package tg.parcauto.api.agence.catalogue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Logos poses d'office sur les operateurs du catalogue par defaut (repris du compte
 * de demonstration). Un fichier par code dans resources/agence/logos, en data URL.
 */
public final class LogosParDefaut {

    private static final Map<String, Optional<String>> CACHE = new ConcurrentHashMap<>();

    private LogosParDefaut() {
    }

    /** Logo du code d'operateur (MIXX, WESTERN_UNION...), nul si aucun n'est fourni. */
    public static String logo(String code) {
        if (code == null) {
            return null;
        }
        return CACHE.computeIfAbsent(code, LogosParDefaut::lire).orElse(null);
    }

    private static Optional<String> lire(String code) {
        if (!code.matches("[A-Z0-9_]+")) {
            return Optional.empty();
        }
        try (InputStream in = LogosParDefaut.class.getResourceAsStream("/agence/logos/" + code + ".txt")) {
            if (in == null) {
                return Optional.empty();
            }
            String valeur = new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim();
            return valeur.startsWith("data:image/") ? Optional.of(valeur) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
