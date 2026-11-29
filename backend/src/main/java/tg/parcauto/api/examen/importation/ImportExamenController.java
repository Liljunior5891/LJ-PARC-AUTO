package tg.parcauto.api.examen.importation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

/** Import Excel des eleves et des questions, et modeles a remplir. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@Tag(name = "Examen - import Excel")
public class ImportExamenController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ImportExamenService service;
    private final PerimetreExamen perimetre;

    @PostMapping(value = "/eleves/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Importe des eleves (tout ou rien) ; rend les mots de passe provisoires")
    public ImportExamenService.ResultatEleves eleves(@RequestParam Long etablissementId,
                                                     @RequestParam(required = false) Long classeId,
                                                     @RequestParam(defaultValue = "false") boolean envoyerIdentifiants,
                                                     @RequestPart("fichier") MultipartFile fichier) {
        return service.importerEleves(etablissementId, classeId, fichier, envoyerIdentifiants);
    }

    @GetMapping("/eleves/import/modele")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> modeleEleves() {
        return xlsx(service.modeleEleves(), "modele-eleves.xlsx");
    }

    @PostMapping(value = "/examens/{id}/questions/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Importe des questions dans l'examen (tout ou rien)")
    public ImportExamenService.ResultatQuestions questions(@PathVariable Long id, @RequestPart("fichier") MultipartFile fichier,
                                                           @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.importerQuestions(id, fichier, perimetre.de(p), p.getId());
    }

    @GetMapping("/questions/import/modele")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    public ResponseEntity<byte[]> modeleQuestions() {
        return xlsx(service.modeleQuestions(), "modele-questions.xlsx");
    }

    private static ResponseEntity<byte[]> xlsx(byte[] contenu, String nom) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nom).build().toString())
                .body(contenu);
    }
}
