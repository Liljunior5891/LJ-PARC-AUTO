package tg.parcauto.api.plateforme.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.security.Autorisations;

import java.util.List;

/** Notifications envoyees par la plateforme : suivi, lecture des messages simules, renvoi. */
@RestController
@RequestMapping("/api/plateforme/notifications")
@PreAuthorize(Autorisations.PLATEFORME)
@RequiredArgsConstructor
@Tag(name = "Plateforme - notifications")
public class NotificationPlateformeController {

    private final ConsultationMessagesService messages;
    private final NotificationService notifications;

    public record Etat(boolean emailBranche, boolean smsBranche, boolean whatsappBranche) {
    }

    @GetMapping("/etat")
    @Operation(summary = "Fournisseurs branches par canal (sinon les messages sont simules)")
    public Etat etat() {
        return new Etat(notifications.fournisseurActif(NotificationService.Canal.EMAIL),
                notifications.fournisseurActif(NotificationService.Canal.SMS),
                notifications.fournisseurActif(NotificationService.Canal.WHATSAPP));
    }

    @GetMapping
    @Operation(summary = "Derniers messages, filtrables par canal, statut et entreprise")
    public List<ConsultationMessagesService.Ligne> lister(@RequestParam(required = false) String canal,
                              @RequestParam(required = false) String statut,
                              @RequestParam(required = false) Long entrepriseId,
                              @RequestParam(defaultValue = "200") int limite) {
        return messages.lister(canal, statut, entrepriseId, limite);
    }

    @PostMapping("/{id}/renvoi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Renvoie un message en echec, abandonne ou simule")
    public void renvoyer(@PathVariable Long id) {
        notifications.renvoyer(id);
    }
}
