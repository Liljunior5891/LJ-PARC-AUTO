package tg.parcauto.api.examen.epreuve;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Medias des questions (image, son, video, PDF) et fichiers remis par les eleves.
 * Le type vient toujours de l'extension, jamais de ce qu'annonce le navigateur.
 */
public final class MediaExamen {

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"),
            Map.entry("mp3", "audio/mpeg"), Map.entry("m4a", "audio/mp4"), Map.entry("ogg", "audio/ogg"),
            Map.entry("wav", "audio/wav"),
            Map.entry("mp4", "video/mp4"), Map.entry("webm", "video/webm"),
            Map.entry("pdf", "application/pdf"));

    /** Medias acceptes dans un enonce. */
    public static final Set<String> EXTENSIONS_MEDIA = TYPES.keySet();

    /** Fichiers que l'eleve peut remettre (si la question ne restreint pas davantage). */
    public static final Set<String> EXTENSIONS_REMISE = Set.of("pdf", "jpg", "jpeg", "png", "webp", "doc", "docx",
            "xls", "xlsx", "ppt", "pptx", "txt", "zip", "mp3", "m4a", "mp4");

    private MediaExamen() {
    }

    public static String extension(String nom) {
        int i = nom == null ? -1 : nom.lastIndexOf('.');
        return i < 0 ? "" : nom.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** Nature du media pour l'affichage : IMAGE, AUDIO, VIDEO, PDF ou null. */
    public static String nature(String nom) {
        String type = TYPES.get(extension(nom));
        if (type == null) {
            return null;
        }
        if (type.startsWith("image/")) {
            return "IMAGE";
        }
        if (type.startsWith("audio/")) {
            return "AUDIO";
        }
        return type.startsWith("video/") ? "VIDEO" : "PDF";
    }

    public static ResponseEntity<Resource> reponse(Resource contenu, String nom) {
        String propre = nom == null || nom.isBlank() ? "fichier" : nom.replaceAll("[\"\\r\\n\\\\]", "");
        String type = TYPES.get(extension(propre));
        return ResponseEntity.ok()
                .contentType(type == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(type))
                .header(HttpHeaders.CONTENT_DISPOSITION, (type == null ? "attachment" : "inline") + "; filename=\"" + propre + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(contenu);
    }
}
