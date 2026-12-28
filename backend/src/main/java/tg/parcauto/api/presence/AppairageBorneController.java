package tg.parcauto.api.presence;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Appairage d'une borne : la tablette saisit le code a 6 chiffres affiche au
 * gerant et recoit son jeton. Le code designe l'entreprise : elle n'est connue
 * qu'apres sa lecture, en SQL direct.
 */
@RestController
@RequestMapping("/api/public/presence/appairage")
@RequiredArgsConstructor
@Tag(name = "Presence - appairage des bornes")
public class AppairageBorneController {

    private final AppairageBorneService appairages;

    public record Demande(String code) {
    }

    @PostMapping
    @Operation(summary = "Echange le code d'appairage contre le jeton de la borne")
    public AffichageBorneService.Appairage appairer(@RequestBody Demande demande, jakarta.servlet.http.HttpServletRequest requete) {
        return appairages.appairer(demande.code(), requete.getRemoteAddr());
    }
}
