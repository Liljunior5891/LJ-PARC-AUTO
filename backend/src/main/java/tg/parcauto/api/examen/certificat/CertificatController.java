package tg.parcauto.api.examen.certificat;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.bilan.BilanController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/** Certificats delivres pour un examen, et leur PDF. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@PreAuthorize("hasAnyRole('ADMIN','PROF')")
@Tag(name = "Examen - certificats")
public class CertificatController {

    private final CertificatService service;
    private final PerimetreExamen perimetre;

    @GetMapping("/examens/{id}/certificats")
    @Operation(summary = "Certificats de l'examen (valables et revoques)")
    public List<CertificatService.CertificatVue> liste(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.liste(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/certificats/{id}/pdf")
    @Operation(summary = "Certificat a imprimer")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return BilanController.fichierPdf(service.pdf(id, perimetre.de(p), p.getId()), "certificat-" + id);
    }
}
