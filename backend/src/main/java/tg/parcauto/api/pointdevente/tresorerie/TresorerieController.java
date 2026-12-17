package tg.parcauto.api.pointdevente.tresorerie;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/**
 * Circuit des especes (option des reglages) : remise du caissier, validation et
 * coffre du gerant, degagement vers l'administrateur, compte de l'entreprise.
 */
@RestController
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@RequestMapping("/api/pdv/tresorerie")
@RequiredArgsConstructor
@Tag(name = "Point de vente - remises, coffre et compte de l'entreprise")
public class TresorerieController {

    private final TresorerieService service;

    // ------------------------------------------------------------ caissier

    @GetMapping("/sessions/{id}")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Somme a remettre et remises de la session")
    public TresorerieService.EtatSession etatSession(@PathVariable Long id,
                                                     @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.etatSession(id, principal);
    }

    @PostMapping("/sessions/{id}/remises")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Envoie au gerant le billettage de la recette (fin de service)")
    public TresorerieService.RemiseDto envoyerRemise(@PathVariable Long id, @Valid @RequestBody TresorerieService.Envoi envoi,
                                                     @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.envoyerRemise(id, envoi, principal);
    }

    // -------------------------------------------------------------- gerant

    @GetMapping("/en-attente")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Nombre de remises et de degagements a valider")
    public TresorerieService.EnAttente enAttente() {
        return service.enAttente();
    }

    @GetMapping("/remises/en-attente")
    @PreAuthorize(Autorisations.PDV_GESTION)
    public List<TresorerieService.RemiseDto> remisesEnAttente() {
        return service.remisesEnAttente();
    }

    @GetMapping("/remises")
    @PreAuthorize(Autorisations.PDV_GESTION)
    public Page<TresorerieService.RemiseDto> historiqueRemises(@RequestParam(defaultValue = "0") int page) {
        return service.historiqueRemises(page);
    }

    @PostMapping("/remises/{id}/validation")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Valide une remise apres recompte : l'argent passe du tiroir au coffre")
    public TresorerieService.RemiseDto validerRemise(@PathVariable Long id,
                                                     @Valid @RequestBody TresorerieService.Validation validation,
                                                     @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.validerRemise(id, validation, principal);
    }

    @PostMapping("/remises/{id}/refus")
    @PreAuthorize(Autorisations.PDV_GESTION)
    public TresorerieService.RemiseDto refuserRemise(@PathVariable Long id, @Valid @RequestBody TresorerieService.Refus refus,
                                                     @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.refuserRemise(id, refus.motif(), principal);
    }

    @GetMapping("/recettes")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Caisses fermees dont la recette reste a verser")
    public List<TresorerieService.Recette> recettesAVerser() {
        return service.recettesAVerser();
    }

    @PostMapping("/recettes/{sessionId}/validation")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Verse la recette d'une caisse fermee au coffre du gerant ou au compte de l'entreprise")
    public TresorerieService.RemiseDto verserRecette(@PathVariable Long sessionId,
                                                     @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.verserRecette(sessionId, principal);
    }

    @DeleteMapping("/recettes/{sessionId}")
    @PreAuthorize(Autorisations.ADMINISTRATION)
    @Operation(summary = "Ecarte une recette deja versee autrement : rien n'est ajoute aux comptes")
    public TresorerieService.RemiseDto ecarterRecette(@PathVariable Long sessionId,
                                                      @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.ecarterRecette(sessionId, principal);
    }

    @GetMapping("/coffre")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Coffre du gerant connecte : solde, mouvements, degagement en cours")
    public TresorerieService.Coffre coffre(@AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.coffre(principal);
    }

    @PostMapping("/degagements")
    @PreAuthorize("hasRole('GERANT')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Depose le coffre en banque : billettage et references du bordereau")
    public TresorerieService.DegagementDto envoyerDegagement(@Valid @RequestBody TresorerieService.EnvoiDepot envoi,
                                                             @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.envoyerDegagement(envoi, principal);
    }

    // ------------------------------------------------------ administrateur

    @GetMapping("/degagements/en-attente")
    @PreAuthorize(Autorisations.ADMINISTRATION)
    public List<TresorerieService.DegagementDto> degagementsEnAttente() {
        return service.degagementsEnAttente();
    }

    @GetMapping("/degagements")
    @PreAuthorize(Autorisations.PDV_GESTION)
    public Page<TresorerieService.DegagementDto> historiqueDegagements(@RequestParam(defaultValue = "0") int page) {
        return service.historiqueDegagements(page);
    }

    @PostMapping("/degagements/{id}/validation")
    @PreAuthorize(Autorisations.ADMINISTRATION)
    @Operation(summary = "Valide un depot apres verification du bordereau : l'argent arrive sur le compte de l'entreprise")
    public TresorerieService.DegagementDto validerDegagement(@PathVariable Long id,
                                                             @Valid @RequestBody TresorerieService.ValidationDepot validation,
                                                             @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.validerDegagement(id, validation, principal);
    }

    @PostMapping(value = "/degagements/{id}/piece", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Joint le bordereau de versement ou le releve de banque du depot")
    public TresorerieService.DegagementDto joindrePiece(@PathVariable Long id,
                                                        @org.springframework.web.bind.annotation.RequestPart("fichier") org.springframework.web.multipart.MultipartFile fichier,
                                                        @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.joindrePiece(id, fichier, principal);
    }

    @GetMapping("/degagements/{id}/piece")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Affiche la piece jointe du depot")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> piece(@PathVariable Long id) {
        DegagementCoffre d = service.degagementAvecPiece(id);
        String nom = d.getPieceNom() == null ? "depot-" + d.getNumero() : d.getPieceNom();
        return tg.parcauto.api.common.FichierServi.reponse(service.piece(d), nom, true);
    }

    @PostMapping("/degagements/{id}/refus")
    @PreAuthorize(Autorisations.ADMINISTRATION)
    public TresorerieService.DegagementDto refuserDegagement(@PathVariable Long id,
                                                             @Valid @RequestBody TresorerieService.Refus refus,
                                                             @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.refuserDegagement(id, refus.motif(), principal);
    }

    @GetMapping("/compte-entreprise")
    @PreAuthorize(Autorisations.ADMINISTRATION)
    @Operation(summary = "Compte de l'entreprise : entrees et soldes des coffres")
    public TresorerieService.CompteEntreprise compteEntreprise() {
        return service.compteEntreprise();
    }
}
