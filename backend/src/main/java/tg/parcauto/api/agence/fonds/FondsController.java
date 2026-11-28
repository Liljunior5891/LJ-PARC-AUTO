package tg.parcauto.api.agence.fonds;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/**
 * Fonds de roulement et apports de capitaux des agences. La consultation suit
 * les droits des credits ou des rapports complets ; la saisie est reservee a
 * l'administrateur, qui gere les apports de toutes les agences.
 */
@RestController
@ModuleRequis(ModuleApplicatif.AGENCES)
@RequestMapping("/api/agences/fonds")
@RequiredArgsConstructor
@Tag(name = "Agences - fonds et apports")
public class FondsController {

    private static final String LECTURE = "hasRole('ADMIN') or @droitsAgence.a('CREDIT_GERER') or @droitsAgence.a('RAPPORTS_COMPLETS')";

    private final FondsService service;

    public record Motif(@NotBlank @Size(max = 500) String motif) {
    }

    @GetMapping
    @PreAuthorize(LECTURE)
    @Operation(summary = "Fonds alloues, soldes reels, manques a injecter et parts des apporteurs")
    public FondsService.Synthese synthese(@RequestParam(required = false) Long agenceId) {
        return service.synthese(agenceId);
    }

    @PutMapping("/comptes/{compteId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Fixe ou retire le fond alloue d'un produit de l'agence")
    public FondsService.LigneFonds fixerFond(@PathVariable Long compteId, @Valid @RequestBody FondsService.FondRequete r) {
        return service.fixerFond(compteId, r);
    }

    @GetMapping("/apporteurs")
    @PreAuthorize(LECTURE)
    @Operation(summary = "Apporteurs et ce que chacun a verse")
    public List<FondsService.ApporteurDto> apporteurs() {
        return service.apporteurs();
    }

    @PostMapping("/apporteurs")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajoute un apporteur")
    public FondsService.ApporteurDto creerApporteur(@Valid @RequestBody FondsService.ApporteurRequete r) {
        return service.creerApporteur(r);
    }

    @PutMapping("/apporteurs/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Modifie, desactive ou reactive un apporteur")
    public FondsService.ApporteurDto modifierApporteur(@PathVariable Long id, @Valid @RequestBody FondsService.ApporteurRequete r) {
        return service.modifierApporteur(id, r);
    }

    @DeleteMapping("/apporteurs/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprime un apporteur qui n'a encore rien verse")
    public void supprimerApporteur(@PathVariable Long id) {
        service.supprimerApporteur(id);
    }

    @GetMapping("/apports")
    @PreAuthorize(LECTURE)
    @Operation(summary = "Apports d'une agence, ou de toutes les agences visibles")
    public List<FondsService.ApportDto> apports(@RequestParam(required = false) Long agenceId) {
        return service.apports(agenceId);
    }

    @PostMapping("/apports")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enregistre un apport d'un apporteur ou un benefice reinvesti")
    public FondsService.ApportDto enregistrer(@Valid @RequestBody FondsService.ApportRequete r,
                                              @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.enregistrer(r, principal);
    }

    @PostMapping("/apports/{id}/annulation")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Annule un apport par l'ecriture inverse")
    public FondsService.ApportDto annuler(@PathVariable Long id, @Valid @RequestBody Motif motif,
                                          @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.annuler(id, motif.motif(), principal);
    }
}
