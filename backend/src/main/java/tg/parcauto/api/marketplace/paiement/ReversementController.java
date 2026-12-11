package tg.parcauto.api.marketplace.paiement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.Autorisations;

/**
 * Ventes en ligne encaissees par Nova : solde de l'entreprise et demandes de reversement (administrateur).
 * Sans controle de module ni de lecture seule : une entreprise qui arrete la Marketplace, ou dont
 * l'abonnement a expire, reclame toujours l'argent que Nova lui doit.
 */
@RestController
@PreAuthorize(Autorisations.ADMINISTRATION)
@RequestMapping("/api/marketplace/reversements")
@RequiredArgsConstructor
@Tag(name = "Marketplace - reversements")
public class ReversementController {

    private final ReversementService service;

    @GetMapping
    @Operation(summary = "Solde a reverser, demandes et commandes payees en ligne")
    public ReversementService.VueEntreprise lire() {
        return service.vueEntreprise(ContexteEntreprise.exiger());
    }

    @PostMapping
    @Operation(summary = "Demande le reversement d'une partie du solde disponible")
    public ReversementService.VueEntreprise demander(@Valid @RequestBody ReversementService.Demande d) {
        return service.demander(ContexteEntreprise.exiger(), d);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Annule une demande encore en attente")
    public ReversementService.VueEntreprise annuler(@PathVariable Long id) {
        return service.annulerDemande(ContexteEntreprise.exiger(), id);
    }
}
