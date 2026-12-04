package tg.parcauto.api.pointdevente.materiaux;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/**
 * Retours de marchandise livree pour echange (Commerce general) : le caissier
 * saisit, le gerant ou l'administrateur valide ou refuse.
 */
@RestController
@ModuleRequis(value = ModuleApplicatif.POINT_DE_VENTE, variante = ReglageMateriauxService.MATERIAUX)
@RequestMapping("/api/pdv/retours")
@RequiredArgsConstructor
@Tag(name = "Point de vente - retours et echanges")
public class RetourClientController {

    private final RetourClientService service;
    private final DocumentMateriauxPdf documents;

    @GetMapping("/vente")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Vente retrouvee par son numero, avec ce qui peut encore en etre rendu")
    public RetourClientService.VenteRetournable vente(@RequestParam String numero,
                                                      @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.venteRetournable(numero, principal);
    }

    @GetMapping
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Retours, du plus recent au plus ancien (filtre par statut)")
    public Page<RetourClientService.Reponse> liste(@RequestParam(required = false) RetourClient.Statut statut,
                                                   @PageableDefault(size = 30) Pageable pageable,
                                                   @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.liste(statut, pageable, principal);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    public RetourClientService.Reponse detail(@PathVariable Long id,
                                              @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.detail(id, principal);
    }

    @GetMapping("/de-la-vente/{venteId}")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    public List<RetourClientService.Reponse> deLaVente(@PathVariable Long venteId,
                                                       @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.deLaVente(venteId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Saisit un retour ; il attend la validation du gerant (valide aussitot s'il est saisi par un gerant)")
    public RetourClientService.Reponse creer(@Valid @RequestBody RetourClientService.Demande d,
                                             @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.creer(d, principal);
    }

    @PostMapping("/{id}/validation")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Valide un retour : stock, vente corrigee, avoir sur le compte du client")
    public RetourClientService.Reponse valider(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.valider(id, principal);
    }

    @PostMapping("/{id}/refus")
    @PreAuthorize(Autorisations.PDV_GESTION)
    public RetourClientService.Reponse refuser(@PathVariable Long id, @Valid @RequestBody RetourClientService.Refus r,
                                               @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.refuser(id, r.motif(), principal);
    }

    @PostMapping("/{id}/annulation")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Retire un retour encore en attente (son auteur ou un gerant)")
    public RetourClientService.Reponse annuler(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return service.annuler(id, principal);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize(Autorisations.PDV_CAISSE)
    @Operation(summary = "Bon de retour au format PDF (A4), a signer par le client")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal principal) {
        RetourClientService.Reponse r = service.detail(id, principal);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename("retour_" + r.numero() + ".pdf").build().toString())
                .body(documents.retour(id));
    }
}
