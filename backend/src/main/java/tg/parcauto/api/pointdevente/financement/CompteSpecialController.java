package tg.parcauto.api.pointdevente.financement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/**
 * Comptes speciaux des produits finances par des associes : l'administrateur les
 * cree et les regle, le gerant les consulte.
 */
@RestController
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@RequestMapping("/api/pdv/comptes-speciaux")
@PreAuthorize(Autorisations.ADMINISTRATION)
@RequiredArgsConstructor
@Tag(name = "Point de vente - comptes speciaux des produits finances")
public class CompteSpecialController {

    private final CompteSpecialService service;

    @GetMapping
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Comptes speciaux, avec solde, stock au cout et capital")
    public List<CompteSpecialService.Resume> lister() {
        return service.lister();
    }

    @GetMapping("/{id}")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Compte special : produits, financeurs et leur part, releve")
    public CompteSpecialService.Detail detail(@PathVariable Long id) {
        return service.detail(id);
    }

    @GetMapping("/formulaire")
    @Operation(summary = "Associes, produits et categories qu'un compte peut prendre")
    public CompteSpecialService.Formulaire formulaire(@RequestParam(required = false) Long compteId) {
        return service.formulaire(compteId);
    }

    @GetMapping("/apercu")
    @Operation(summary = "Nom propose, nombre de produits et stock au cout des produits choisis")
    public CompteSpecialService.Apercu apercu(@RequestParam(defaultValue = "") List<Long> articleIds,
                                              @RequestParam(defaultValue = "") List<Long> categorieIds) {
        return service.apercu(new CompteSpecialService.PerimetreRequete(articleIds, categorieIds));
    }

    @PostMapping("/assistant")
    @Operation(summary = "Cree un compte en une fois : produits, financeurs, parts de marge, stock reparti")
    public CompteSpecialService.Detail assistant(@Valid @RequestBody CompteSpecialService.Assistant requete,
                                                 @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.assistant(requete, principal);
    }

    @PostMapping
    @Operation(summary = "Cree un compte special")
    public CompteSpecialService.Resume creer(@Valid @RequestBody CompteSpecialService.CompteRequete requete) {
        return service.creer(requete);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Renomme un compte special")
    public CompteSpecialService.Resume modifier(@PathVariable Long id,
                                                @Valid @RequestBody CompteSpecialService.CompteRequete requete) {
        return service.modifier(id, requete);
    }

    @PutMapping("/{id}/perimetre")
    @Operation(summary = "Remplace les produits et categories du compte ; le stock suit au cout d'achat")
    public CompteSpecialService.Detail perimetre(@PathVariable Long id,
                                                 @Valid @RequestBody CompteSpecialService.PerimetreRequete requete,
                                                 @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.remplacerPerimetre(id, requete, principal);
    }

    @PutMapping("/{id}/financeurs")
    @Operation(summary = "Remplace les financeurs et leurs taux de financement")
    public CompteSpecialService.Detail financeurs(@PathVariable Long id,
                                                  @Valid @RequestBody CompteSpecialService.FinanceursRequete requete) {
        return service.remplacerFinanceurs(id, requete);
    }

    @PostMapping("/{id}/ecritures")
    @Operation(summary = "Capital d'ouverture d'un financeur, ou affectation de l'entreprise")
    public CompteSpecialService.Detail ecrire(@PathVariable Long id,
                                              @Valid @RequestBody CompteSpecialService.EcritureRequete requete,
                                              @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.ecrire(id, requete, principal);
    }

    @PostMapping("/{id}/ecritures/{ecritureId}/annulation")
    @Operation(summary = "Annule une ecriture saisie a la main")
    public CompteSpecialService.Detail annuler(@PathVariable Long id, @PathVariable Long ecritureId,
                                               @Valid @RequestBody CompteSpecialService.Annulation annulation,
                                               @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.annulerEcriture(id, ecritureId, annulation.motif(), principal);
    }

    @PostMapping("/{id}/retraits")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Demande de retrait ou de depart d'un financeur ; l'administrateur valide")
    public CompteSpecialService.RetraitDto demanderRetrait(@PathVariable Long id,
                                                           @Valid @RequestBody CompteSpecialService.RetraitRequete requete,
                                                           @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.demanderRetrait(id, requete, principal);
    }

    @GetMapping("/retraits/formulaire")
    @Operation(summary = "Coffres d'ou peut sortir un versement")
    public CompteSpecialService.FormulaireVersement formulaireVersement() {
        return service.formulaireVersement();
    }

    @PostMapping("/retraits/{retraitId}/validation")
    @Operation(summary = "Valide un retrait ou un depart, avec son versement")
    public CompteSpecialService.RetraitDto validerRetrait(@PathVariable Long retraitId,
                                                          @Valid @RequestBody CompteSpecialService.Versement versement,
                                                          @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.validerRetrait(retraitId, versement, principal);
    }

    @PostMapping("/retraits/{retraitId}/refus")
    @Operation(summary = "Refuse une demande de retrait ou de depart")
    public CompteSpecialService.RetraitDto refuserRetrait(@PathVariable Long retraitId,
                                                          @Valid @RequestBody CompteSpecialService.Annulation refus,
                                                          @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.refuserRetrait(retraitId, refus.motif(), principal);
    }

    @PostMapping("/retraits/{retraitId}/annulation")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Annule une demande ; un versement deja fait, par l'administrateur seul")
    public CompteSpecialService.RetraitDto annulerRetrait(@PathVariable Long retraitId,
                                                          @Valid @RequestBody CompteSpecialService.Annulation annulation,
                                                          @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.annulerRetrait(retraitId, annulation.motif(), principal);
    }

    @PostMapping("/{id}/activation")
    @Operation(summary = "Ferme ou rouvre un compte special")
    public CompteSpecialService.Resume activer(@PathVariable Long id, @RequestParam boolean actif) {
        return service.activer(id, actif);
    }
}
