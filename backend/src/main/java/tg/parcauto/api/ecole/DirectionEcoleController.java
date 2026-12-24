package tg.parcauto.api.ecole;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.util.List;

/** Direction et secretariat : tableau de bord, fin d'annee, certificats, preinscriptions. */
@RestController
@RequestMapping("/api/ecole")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.ECOLE)
@PreAuthorize("hasAnyRole('ADMIN','SECRETARIAT_ECOLE')")
@Tag(name = "Ecole - direction")
public class DirectionEcoleController {

    private final AccesEcole acces;
    private final TableauDeBordEcoleService tableau;
    private final PassagesService passages;
    private final DocumentsEcoleService documents;
    private final PreinscriptionService preinscriptions;

    @GetMapping("/tableau-de-bord")
    public TableauDeBordEcoleService.Tableau tableau(@RequestParam Long anneeId, @RequestParam(required = false) Long periodeId,
                                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return tableau.lire(anneeId, periodeId, du, au);
    }

    // ------------------------------------------------------------- fin d'annee

    @PostMapping("/annee-suivante")
    @ResponseStatus(HttpStatus.CREATED)
    public StructureService.AnneeVue preparer(@Valid @RequestBody PassagesService.AnneeSuivante r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return passages.preparer(r);
    }

    @GetMapping("/passages")
    public PassagesService.Passage passage(@RequestParam Long classeId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return passages.passage(classeId);
    }

    @PostMapping("/passages")
    public PassagesService.Resultat appliquer(@Valid @RequestBody PassagesService.Demande r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return passages.appliquer(r);
    }

    // ------------------------------------------------------------- certificats

    @GetMapping("/certificats")
    public List<DocumentsEcoleService.LigneRegistre> registre(@RequestParam Long anneeId) {
        return documents.registre(anneeId);
    }

    @GetMapping("/certificats/{id}")
    public DocumentsEcoleService.Imprimable certificat(@PathVariable Long id) {
        return documents.lire(id);
    }

    @PostMapping("/certificats")
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentsEcoleService.Imprimable delivrer(@Valid @RequestBody DocumentsEcoleService.Requete r,
                                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        return documents.delivrer(r, p.getNomComplet());
    }

    // ------------------------------------------------------------- preinscriptions

    @GetMapping("/preinscriptions")
    public List<PreinscriptionService.Vue> preinscriptions(@RequestParam Long etablissementId) {
        return preinscriptions.lister(etablissementId);
    }

    @GetMapping("/preinscriptions/pieces/{id}")
    public ResponseEntity<Resource> piece(@PathVariable Long id) {
        return preinscriptions.piece(id);
    }

    public record Acceptation(Long classeId) {
    }

    @PostMapping("/preinscriptions/{id}/accepter")
    public ScolariteService.InscriptionVue accepter(@PathVariable Long id, @RequestBody Acceptation r,
                                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        return preinscriptions.accepter(id, r.classeId(), p.getNomComplet());
    }

    public record Refus(@NotBlank @Size(max = 255) String motif) {
    }

    @PostMapping("/preinscriptions/{id}/refuser")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void refuser(@PathVariable Long id, @Valid @RequestBody Refus r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        preinscriptions.refuser(id, r.motif(), p.getNomComplet());
    }
}
