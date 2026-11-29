package tg.parcauto.api.examen.concours;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

/** Inscriptions en ligne a un concours, vues par l'etablissement. */
@RestController
@RequestMapping("/api/examen/examens/{id}/inscriptions")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@PreAuthorize("hasAnyRole('ADMIN','PROF')")
@Tag(name = "Examen - concours")
public class InscriptionsController {

    private final ConcoursService service;
    private final PerimetreExamen perimetre;

    @GetMapping
    @Operation(summary = "Candidats inscrits, paiements et sommes encaissees")
    public ConcoursService.ListeInscriptions liste(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.liste(id, perimetre.de(p), p.getId());
    }
}
