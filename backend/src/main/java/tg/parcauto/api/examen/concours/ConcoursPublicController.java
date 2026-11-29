package tg.parcauto.api.examen.concours;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.passation.ContexteEleveInterceptor;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

import java.util.List;

/**
 * Concours ouverts au public, sans compte : l'entreprise vient du code de
 * l'etablissement dans l'adresse ({@link ContexteEleveInterceptor}).
 */
@RestController
@RequestMapping("/api/public/examen/etablissements/{code}/concours")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.EXAMEN, publique = true)
@Tag(name = "Examen - concours publics")
public class ConcoursPublicController {

    private final ConcoursService service;
    private final InscriptionConcours inscription;

    @GetMapping
    @Operation(summary = "Concours ouverts aux inscriptions dans l'etablissement")
    public List<ConcoursService.ConcoursPublic> ouverts(@PathVariable String code, HttpServletRequest requete) {
        return service.ouverts(etablissement(requete));
    }

    @GetMapping("/{id}")
    public ConcoursService.ConcoursPublic detail(@PathVariable String code, @PathVariable Long id, HttpServletRequest requete) {
        return service.detail(etablissement(requete), id);
    }

    @PostMapping("/{id}/inscriptions")
    @Operation(summary = "Inscription du candidat ; demande de paiement envoyee sur son telephone si le concours est payant")
    public ConcoursService.Suivi inscrire(@PathVariable String code, @PathVariable Long id,
                                          @Valid @RequestBody ConcoursService.Demande d, HttpServletRequest requete) {
        return inscription.inscrire(etablissement(requete), id, d, requete.getRemoteAddr());
    }

    @GetMapping("/suivi/{jeton}")
    @Operation(summary = "Etat de l'inscription ; identifiants montres une seule fois apres le paiement")
    public ConcoursService.Suivi suivi(@PathVariable String code, @PathVariable String jeton, HttpServletRequest requete) {
        return inscription.suivi(etablissement(requete), jeton);
    }

    private static Long etablissement(HttpServletRequest requete) {
        return (Long) requete.getAttribute(ContexteEleveInterceptor.ETABLISSEMENT);
    }
}
