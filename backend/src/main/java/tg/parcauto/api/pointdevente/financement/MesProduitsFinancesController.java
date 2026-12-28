package tg.parcauto.api.pointdevente.financement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.plateforme.module.OuvertAuxAssocies;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.util.List;

/**
 * Espace de l'associe financeur : il voit les comptes qu'il finance, sa part,
 * ses produits et ses retraits, et demande lui-meme un retrait ou son depart.
 */
@RestController
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@OuvertAuxAssocies
@RequestMapping("/api/pdv/mes-produits-finances")
@PreAuthorize("hasRole('ASSOCIE')")
@RequiredArgsConstructor
@Tag(name = "Point de vente - produits finances (espace associe)")
public class MesProduitsFinancesController {

    private final EspaceFinanceurService espaceFinanceur;

    @GetMapping
    @Operation(summary = "Comptes que l'associe connecte finance, avec sa part et ses produits sur la periode")
    public List<EspaceFinanceurService.MonCompte> mesComptes(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fin,
            @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return espaceFinanceur.mesComptes(principal, debut, fin);
    }

    @PostMapping("/{id}/retraits")
    @Operation(summary = "L'associe demande un retrait ou son depart ; l'administrateur valide")
    public CompteSpecialService.RetraitDto demander(@PathVariable Long id,
                                                    @Valid @RequestBody EspaceFinanceurService.MaDemande demande,
                                                    @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return espaceFinanceur.demanderMonRetrait(id, demande, principal);
    }

    @PostMapping("/retraits/{retraitId}/annulation")
    @Operation(summary = "L'associe annule sa propre demande tant qu'elle n'est pas validee")
    public CompteSpecialService.RetraitDto annuler(@PathVariable Long retraitId,
                                                   @Valid @RequestBody EcritureCompteService.Annulation annulation,
                                                   @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return espaceFinanceur.annulerMaDemande(retraitId, annulation.motif(), principal);
    }
}
