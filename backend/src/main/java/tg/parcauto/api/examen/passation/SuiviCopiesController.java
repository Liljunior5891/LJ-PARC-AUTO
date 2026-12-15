package tg.parcauto.api.examen.passation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/** Suivi des copies : etat de chaque eleve, journal, deblocage, temps ajoute. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@Tag(name = "Examen - suivi des copies")
public class SuiviCopiesController {

    private static final String SURVEILLANCE = "hasAnyRole('ADMIN','SURVEILLANT','PROF')";

    private final SuiviCopiesService service;
    private final HorsLigneService horsLigne;
    private final SalleExamenService salle;
    private final PerimetreExamen perimetre;

    @GetMapping("/examens/{id}/suivi")
    @Operation(summary = "Eleves attendus et etat de leur copie")
    public SuiviCopiesService.Suivi suivi(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.suivi(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/copies/{id}/incidents")
    @Operation(summary = "Journal d'une copie : sorties, reseau, deblocages, remise")
    public List<SuiviCopiesService.IncidentVue> incidents(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.incidents(id, perimetre.de(p), p.getId());
    }

    @PostMapping("/copies/{id}/deblocage")
    @PreAuthorize(SURVEILLANCE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void debloquer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        service.debloquer(id, p.getNomComplet(), perimetre.de(p), p.getId());
    }

    @PostMapping("/copies/{id}/temps")
    @PreAuthorize(SURVEILLANCE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ajouterTemps(@PathVariable Long id, @RequestParam int minutes, @AuthenticationPrincipal UtilisateurPrincipal p) {
        service.ajouterTemps(id, minutes, p.getNomComplet(), perimetre.de(p), p.getId());
    }

    @GetMapping("/examens/{id}/entree")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Code de la salle (QR et 6 chiffres), qui change toutes les 30 s")
    public SuiviCopiesService.EntreeSalle entree(@PathVariable Long id, @RequestParam String origine,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.entree(id, origine, perimetre.de(p), p.getId());
    }

    @GetMapping("/copies/{id}/photos")
    @PreAuthorize(SURVEILLANCE)
    public List<SuiviCopiesService.PhotoVue> photos(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.photos(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/photos/{id}")
    @PreAuthorize(SURVEILLANCE)
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> photo(
            @PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.IMAGE_JPEG)
                .header("Cache-Control", "private, max-age=3600")
                .body(service.photo(id, perimetre.de(p), p.getId()));
    }

    @GetMapping("/examens/{id}/hors-ligne")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Code de depart et codes de prolongation, pour composer sans internet")
    public HorsLigneService.CodesSurveillant codesHorsLigne(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return horsLigne.codes(id, perimetre.de(p), p.getId());
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/examens/{id}/hors-ligne/preparations")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Annule les sujets telecharges pour le hors ligne (questions de nouveau modifiables)")
    public void annulerTelechargements(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        horsLigne.annulerTelechargements(id, perimetre.de(p), p.getId());
    }

    @PostMapping(value = "/examens/{id}/copies-hors-ligne", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Importe les copies exportees en fichier par des appareils restes sans internet")
    public java.util.List<HorsLigneService.ResultatImport> importerCopies(@PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestPart("fichiers") java.util.List<org.springframework.web.multipart.MultipartFile> fichiers,
            @AuthenticationPrincipal UtilisateurPrincipal p) {
        if (fichiers.size() > 200) {
            throw new tg.parcauto.api.common.BusinessException("200 fichiers au plus a la fois");
        }
        return salle.importerFichiers(id, fichiers, perimetre.de(p), p.getId());
    }

    @GetMapping("/examens/{id}/salle")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Paquet a importer sur le kit de salle (examen, questions, medias, eleves attendus)")
    public org.springframework.http.ResponseEntity<byte[]> paquetSalle(@PathVariable Long id, @RequestParam String origine,
            @AuthenticationPrincipal UtilisateurPrincipal p) throws java.io.IOException {
        byte[] contenu = SalleExamenService.JSON.writeValueAsBytes(salle.paquet(id, origine, perimetre.de(p), p.getId()));
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"kit-salle-examen-" + id + ".json\"")
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .body(contenu);
    }

    @PostMapping("/copies/{id}/remise")
    @PreAuthorize(SURVEILLANCE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remet la copie a la place de l'eleve")
    public void remettre(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        service.remettre(id, p.getNomComplet(), perimetre.de(p), p.getId());
    }
}
