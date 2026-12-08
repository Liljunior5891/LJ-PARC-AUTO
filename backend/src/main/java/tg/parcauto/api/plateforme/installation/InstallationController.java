package tg.parcauto.api.plateforme.installation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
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

    /**
     * @param modules      libelles des modules, avec le type d'activite retenu par la licence
     * @param valableJusqu nul : licence sans fin
     */
    public record LicenceVue(String numero, String client, List<String> modules, LocalDate emiseLe,
                             LocalDate valableJusqu) {
    }

    @GetMapping("/api/licence")
    @PreAuthorize(tg.parcauto.api.security.Autorisations.ADMINISTRATION)
    @Operation(summary = "Licence de l'installation privee (administrateur) ; absente sur le service en ligne")
    public LicenceVue licence() {
        Licence l = installation.licence();
        if (l == null) {
            throw new tg.parcauto.api.common.ResourceNotFoundException("Pas de licence sur le service en ligne");
        }
        List<String> modules = l.modules().entrySet().stream()
                .map(e -> e.getKey().getLibelle() + (e.getValue() == null ? "" : " (" + e.getKey().getVariantes().stream()
                        .filter(v -> v.code().equals(e.getValue())).map(v -> v.libelle()).findFirst().orElse(e.getValue()) + ")"))
                .toList();
        return new LicenceVue(l.numero(), l.client(), modules, l.emiseLe(), l.valableJusqu());
    }
}
