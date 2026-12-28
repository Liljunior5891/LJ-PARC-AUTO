package tg.parcauto.api.plateforme.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.common.notification.WhatsAppWaha;
import tg.parcauto.api.security.Autorisations;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reglage de WhatsApp (serveur WAHA) par le super-administrateur : adresse,
 * cle d'API, session, activation ; liaison du compte WhatsApp par code QR et
 * message d'essai.
 */
@RestController
@RequestMapping("/api/plateforme/whatsapp")
@PreAuthorize(Autorisations.PLATEFORME)
@RequiredArgsConstructor
@Tag(name = "Plateforme - WhatsApp (WAHA)")
public class WhatsAppPlateformeController {

    private final ReglageWhatsAppService reglages;
    private final WhatsAppWaha waha;
    private final JournalActiviteService journal;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;

    public record Essai(@NotBlank @Size(max = 30) String telephone) {
    }

    @GetMapping
    @Operation(summary = "Reglage actuel")
    public ReglageWhatsAppService.Vue lire() {
        return reglages.lire();
    }

    @PutMapping
    @Operation(summary = "Enregistre le reglage")
    public ReglageWhatsAppService.Vue enregistrer(@Valid @RequestBody ReglageWhatsAppService.Modification m) {
        return reglages.enregistrer(m);
    }

    @GetMapping("/session")
    @Operation(summary = "Etat de la session WAHA (SCAN_QR_CODE, WORKING...) et compte relie")
    public Map<String, Object> session() {
        Map<String, Object> s = waha.etatSession();
        Map<String, Object> vue = new LinkedHashMap<>();
        vue.put("statut", s.get("status"));
        if (s.get("me") instanceof Map<?, ?> me) {
            vue.put("numero", me.get("id"));
            vue.put("nom", me.get("pushName"));
        }
        return vue;
    }

    @PostMapping("/session/demarrer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Cree ou redemarre la session")
    public void demarrer() {
        waha.demarrer();
        journal.plateforme("DEMARRAGE", "ReglageWhatsApp", "WhatsApp (WAHA)", 1L, "Session WhatsApp demarree", null, null);
    }

    @GetMapping("/session/qr")
    @Operation(summary = "Code QR a scanner dans WhatsApp, Appareils connectes (image PNG en base 64)")
    public Map<String, Object> qr() {
        Map<String, Object> q = waha.codeQr();
        return Map.of("mimetype", String.valueOf(q.getOrDefault("mimetype", "image/png")),
                "data", String.valueOf(q.getOrDefault("data", "")));
    }

    @PostMapping("/session/deconnecter")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delie le compte WhatsApp")
    public void deconnecter() {
        waha.deconnecter();
        journal.plateforme("DECONNEXION", "ReglageWhatsApp", "WhatsApp (WAHA)", 1L, "Compte WhatsApp delie", null, null);
    }

    @PostMapping("/essai")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Envoie tout de suite un message d'essai")
    public void essai(@Valid @RequestBody Essai e) {
        limiteur.exiger("whatsapp-essai-plateforme", 5, java.time.Duration.ofMinutes(10),
                "Trop de messages d'essai : patientez quelques minutes");
        waha.essayer(e.telephone(), "*Message d'essai*\nLes notifications WhatsApp de Nova fonctionnent.\n\n_Nova_");
    }
}
