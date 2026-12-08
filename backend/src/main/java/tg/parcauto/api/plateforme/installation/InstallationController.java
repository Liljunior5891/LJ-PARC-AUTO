package tg.parcauto.api.plateforme.installation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Installation")
public class InstallationController {

    private final InstallationPrivee installation;

    /**
     * @param privee  vrai sur le serveur d'un client : pas de page de presentation, d'inscription ni d'abonnement
     * @param modules modules de l'installation privee (vide sur le service en ligne)
     */
    public record Etat(boolean privee, List<String> modules) {
    }

    @GetMapping("/api/public/installation")
    @Operation(summary = "Service en ligne ou installation privee chez un client")
    public Etat etat() {
        return new Etat(installation.active(), installation.modules().keySet().stream().map(Enum::name).toList());
    }
}
