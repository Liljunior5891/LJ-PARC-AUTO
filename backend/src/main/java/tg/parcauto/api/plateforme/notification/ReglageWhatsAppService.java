package tg.parcauto.api.plateforme.notification;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.audit.EcritureJournal;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.common.notification.WhatsAppWaha;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reglage du serveur WhatsApp de la plateforme ; la cle d'API ne ressort jamais.
 */
@Service
@RequiredArgsConstructor
public class ReglageWhatsAppService {

    private final JdbcTemplate jdbc;
    private final WhatsAppWaha waha;
    private final JournalActiviteService journal;

    /** Reglage affiche : la cle n'est jamais renvoyee, seulement sa presence. */
    public record Vue(boolean actif, String url, boolean cleDefinie, String session, int pauseMs) {
    }

    /**
     * Modification ; une cle vide garde la cle enregistree.
     */
    public record Modification(boolean actif,
                               @NotBlank @Size(max = 200) @Pattern(regexp = "^https?://[^\\s]+$",
                                       message = "Adresse http:// ou https:// attendue") String url,
                               @Size(max = 200) String cleApi,
                               @NotBlank @Size(max = 60) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String session,
                               @Min(0) @Max(60_000) int pauseMs) {
    }

    public Vue lire() {
        WhatsAppWaha.Reglage r = waha.reglage();
        return new Vue(r.actif(), r.url(), r.cleApi() != null && !r.cleApi().isBlank(), r.session(), r.pauseMs());
    }

    public Vue enregistrer(Modification m) {
        Vue avant = lire();
        String cle = m.cleApi() == null || m.cleApi().isBlank() ? null : m.cleApi().trim();
        String url = m.url().trim().replaceAll("/+$", "");
        if (url.matches("^https?://[^/]*@.*")) {
            throw new tg.parcauto.api.common.BusinessException("Adresse refusee : pas d'identifiants dans l'adresse du serveur.");
        }
        // La cle enregistree ne part jamais vers une nouvelle adresse : elle doit etre ressaisie.
        if (cle == null && avant.cleDefinie() && !url.equalsIgnoreCase(avant.url())) {
            throw new tg.parcauto.api.common.BusinessException(
                    "Vous changez l'adresse du serveur : ressaisissez la cle d'API pour cette adresse.");
        }
        jdbc.update("""
                update plateforme_whatsapp set actif = ?, url = ?, cle_api = coalesce(?, cle_api), session = ?, pause_ms = ?,
                       modifie_le = now(), modifie_par = ?
                where id = 1
                """, m.actif(), url, cle == null ? null : waha.cleAStocker(cle), m.session().trim(), m.pauseMs(),
                EcritureJournal.contexte().auteurNom());
        waha.oublierReglage();
        Vue apres = lire();
        journal.plateforme("MODIFICATION", "ReglageWhatsApp", "WhatsApp (WAHA)", 1L,
                "Reglage WhatsApp modifie" + (cle != null ? " (nouvelle cle d'API)" : ""), resume(avant), resume(apres));
        return apres;
    }

    private static Map<String, String> resume(Vue v) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("actif", String.valueOf(v.actif()));
        m.put("url", v.url());
        m.put("session", v.session());
        m.put("pauseMs", String.valueOf(v.pauseMs()));
        return m;
    }
}
