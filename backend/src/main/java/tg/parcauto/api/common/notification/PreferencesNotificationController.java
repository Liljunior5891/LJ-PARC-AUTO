package tg.parcauto.api.common.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import tg.parcauto.api.security.Autorisations;

import java.util.Map;

/**
 * Choix, par l'administrateur de l'entreprise, des notifications recues par
 * WhatsApp (numero de l'inscription) et par e-mail (administrateurs).
 */
@RestController
@RequestMapping("/api/notifications/preferences")
@PreAuthorize(Autorisations.ADMINISTRATION)
@RequiredArgsConstructor
@Tag(name = "Notifications - preferences")
public class PreferencesNotificationController {

    private final PreferencesNotificationService preferences;
    private final NumeroWhatsAppService numeroWhatsApp;

    public record Confirmation(@jakarta.validation.constraints.NotBlank
                               @jakarta.validation.constraints.Size(max = 12) String code) {
    }

    @GetMapping
    @Operation(summary = "Types de notification proposes (selon les modules actifs) et choix de l'entreprise")
    public PreferencesNotificationService.Vue lire() {
        return preferences.lire();
    }

    @PutMapping
    @Operation(summary = "Enregistre les choix")
    public PreferencesNotificationService.Vue enregistrer(@Valid @RequestBody PreferencesNotificationService.Enregistrement e) {
        return preferences.enregistrer(e);
    }

    @PostMapping("/essai")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Envoie un message d'essai sur WhatsApp au numero de l'entreprise (une fois par minute)")
    public void essai() {
        numeroWhatsApp.essai();
    }

    @PostMapping("/verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Envoie un code de confirmation sur WhatsApp au numero de l'entreprise")
    public Map<String, String> demanderCode() {
        return Map.of("numero", numeroWhatsApp.demanderCode());
    }

    @PostMapping("/verification/confirmation")
    @Operation(summary = "Valide le code recu : le numero recoit desormais les notifications WhatsApp")
    public PreferencesNotificationService.Vue confirmerCode(@Valid @RequestBody Confirmation c) {
        numeroWhatsApp.confirmerCode(c.code());
        return preferences.lire();
    }
}
