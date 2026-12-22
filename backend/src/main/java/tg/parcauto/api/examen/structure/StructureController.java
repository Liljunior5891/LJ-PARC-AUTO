package tg.parcauto.api.examen.structure;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/** Structure de l'institution : etablissements, annees, periodes, filieres, classes, matieres. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.EXAMEN, ouAussi = ModuleApplicatif.ECOLE)
@Tag(name = "Examen - structure")
public class StructureController {

    private static final String ADMIN = "hasRole('ADMIN')";

    private final StructureService service;
    private final PerimetreExamen perimetre;

    @GetMapping("/etablissements")
    @Operation(summary = "Etablissements visibles : tous pour l'administrateur, ceux de ses classes pour le prof")
    public List<StructureService.EtablissementVue> etablissements(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.etablissements(perimetre.de(p));
    }

    @GetMapping("/etablissements/{id}/structure")
    @Operation(summary = "Annees et periodes, filieres, classes et matieres d'un etablissement")
    public StructureService.Structure structure(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        PerimetreExamen.Perimetre pe = perimetre.de(p);
        if (!pe.tout() && !pe.etablissements().contains(id)) {
            throw new AccessDeniedException("Vous n'enseignez pas dans cet etablissement");
        }
        return service.structure(id);
    }

    @PostMapping("/etablissements")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public StructureService.EtablissementVue creerEtablissement(@Valid @RequestBody StructureService.EtablissementRequete r) {
        return service.creerEtablissement(r);
    }

    @PutMapping("/etablissements/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.EtablissementVue modifierEtablissement(@PathVariable Long id,
                                                                  @Valid @RequestBody StructureService.EtablissementRequete r) {
        return service.modifierEtablissement(id, r);
    }

    @PostMapping(value = "/etablissements/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(ADMIN)
    @Operation(summary = "Remplace le logo de l'etablissement (espace eleve et bulletins)")
    public StructureService.EtablissementVue remplacerLogo(@PathVariable Long id, @RequestParam("fichier") MultipartFile fichier) {
        return service.remplacerLogo(id, fichier);
    }

    @DeleteMapping("/etablissements/{id}/logo")
    @PreAuthorize(ADMIN)
    public StructureService.EtablissementVue supprimerLogo(@PathVariable Long id) {
        return service.supprimerLogo(id);
    }

    /** Logo en PNG ; 404 sans logo. */
    public static ResponseEntity<byte[]> image(java.util.Optional<byte[]> octets) {
        return octets.map(o -> ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                        .cacheControl(CacheControl.noCache()).body(o))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/classes/{id}/coefficients")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Coefficients propres a la classe (matiere -> coefficient) ; les autres matieres gardent celui de l'etablissement")
    public StructureService.ClasseVue modifierCoefficients(@PathVariable Long id,
                                                           @RequestBody java.util.Map<Long, java.math.BigDecimal> coefficients) {
        return service.modifierCoefficients(id, coefficients);
    }

    @PostMapping("/annees")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cree une annee scolaire et ses trimestres ou semestres")
    public StructureService.AnneeVue creerAnnee(@Valid @RequestBody StructureService.AnneeRequete r) {
        return service.creerAnnee(r);
    }

    @PutMapping("/annees/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.AnneeVue modifierAnnee(@PathVariable Long id, @Valid @RequestBody StructureService.AnneeRequete r) {
        return service.modifierAnnee(id, r);
    }

    @PutMapping("/periodes/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.PeriodeVue modifierPeriode(@PathVariable Long id,
                                                       @Valid @RequestBody StructureService.PeriodeRequete r) {
        return service.modifierPeriode(id, r);
    }

    @PostMapping("/filieres")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public StructureService.FiliereVue creerFiliere(@Valid @RequestBody StructureService.FiliereRequete r) {
        return service.creerFiliere(r);
    }

    @PutMapping("/filieres/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.FiliereVue modifierFiliere(@PathVariable Long id,
                                                       @Valid @RequestBody StructureService.FiliereRequete r) {
        return service.modifierFiliere(id, r);
    }

    @PostMapping("/classes")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public StructureService.ClasseVue creerClasse(@Valid @RequestBody StructureService.ClasseRequete r) {
        return service.creerClasse(r);
    }

    @PutMapping("/classes/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.ClasseVue modifierClasse(@PathVariable Long id, @Valid @RequestBody StructureService.ClasseRequete r) {
        return service.modifierClasse(id, r);
    }

    @PostMapping("/matieres")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public StructureService.MatiereVue creerMatiere(@Valid @RequestBody StructureService.MatiereRequete r) {
        return service.creerMatiere(r);
    }

    @PutMapping("/matieres/{id}")
    @PreAuthorize(ADMIN)
    public StructureService.MatiereVue modifierMatiere(@PathVariable Long id,
                                                       @Valid @RequestBody StructureService.MatiereRequete r) {
        return service.modifierMatiere(id, r);
    }
}
