package tg.parcauto.api.marketplace.paiement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.security.Autorisations;

/** Console super-admin : commission, reversements aux entreprises et remboursements des clients. */
@RestController
@PreAuthorize(Autorisations.PLATEFORME)
@RequestMapping("/api/plateforme/reversements")
@RequiredArgsConstructor
@Tag(name = "Plateforme - reversements Marketplace")
public class ReversementPlateformeController {

    private final ReversementService service;

    @GetMapping
    @Operation(summary = "Soldes des entreprises, demandes a traiter, commandes a rembourser")
    public ReversementService.VuePlateforme lire() {
        return service.vuePlateforme();
    }

    @PutMapping("/commission")
    @Operation(summary = "Taux de commission sur les ventes en ligne (applique aux paiements suivants)")
    public ReversementService.VuePlateforme commission(@Valid @RequestBody ReversementService.Commission c) {
        return service.commission(c);
    }

    @PostMapping("/{id}/payer")
    @Operation(summary = "Marque une demande comme payee (reference du transfert ou du virement)")
    public ReversementService.VuePlateforme payer(@PathVariable Long id, @Valid @RequestBody ReversementService.Traitement t) {
        return service.payer(id, t);
    }

    @PostMapping("/{id}/refuser")
    @Operation(summary = "Refuse une demande, avec son motif")
    public ReversementService.VuePlateforme refuser(@PathVariable Long id, @Valid @RequestBody ReversementService.Traitement t) {
        return service.refuser(id, t);
    }

    @PostMapping("/remboursements/{commandeId}")
    @Operation(summary = "Commande payee puis annulee : remboursement fait au client")
    public ReversementService.VuePlateforme rembourser(@PathVariable Long commandeId,
                                                       @Valid @RequestBody ReversementService.Traitement t) {
        return service.rembourser(commandeId, t);
    }

    @PostMapping("/paiements/{reference}/rembourser")
    @Operation(summary = "Paiement de trop (double paiement, commande deja reglee) : remboursement fait au client")
    public ReversementService.VuePlateforme rembourserPaiement(@PathVariable String reference,
                                                               @Valid @RequestBody ReversementService.Traitement t) {
        return service.rembourserPaiement(reference, t);
    }
}
