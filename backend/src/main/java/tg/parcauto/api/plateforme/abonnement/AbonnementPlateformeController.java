package tg.parcauto.api.plateforme.abonnement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.security.Autorisations;

import java.util.List;

/** Console de l'exploitant : formules (prix par module), reglages, paiements et abonnements des entreprises. */
@RestController
@RequestMapping("/api/plateforme/abonnements")
@RequiredArgsConstructor
@PreAuthorize(Autorisations.PLATEFORME)
@Tag(name = "Plateforme - abonnements")
public class AbonnementPlateformeController {

    private final AbonnementService abonnements;
    private final PaiementAbonnementService paiementsAbonnement;
    private final FormuleService formulesAbonnement;
    private final ParametresAbonnementService parametresAbonnement;
    private final DevisAbonnementService devisAbonnement;
    private final PreuvePaiementService preuves;

    public record Rejet(String motif) {
    }

    @GetMapping
    @Operation(summary = "Abonnement de chaque entreprise : etat, echeance, formule et consommation")
    public List<AbonnementService.AbonnementVue> abonnements() {
        return abonnements.tousLesAbonnements();
    }

    @GetMapping("/entreprises/{id}")
    public AbonnementService.AbonnementVue abonnement(@PathVariable Long id) {
        return abonnements.vueAbonnement(id);
    }

    @GetMapping("/entreprises/{id}/paiements")
    public List<PaiementAbonnementService.PaiementVue> paiementsEntreprise(@PathVariable Long id) {
        return paiementsAbonnement.paiementsDe(id);
    }

    @PostMapping("/entreprises/{id}/paiements")
    @Operation(summary = "Enregistre un paiement recu ; il est valide aussitot")
    public PaiementAbonnementService.PaiementVue enregistrer(@PathVariable Long id,
                                                             @Valid @RequestBody PaiementAbonnementService.Saisie saisie,
                                                             Authentication auth) {
        return paiementsAbonnement.enregistrer(id, saisie, auth.getName());
    }

    @PostMapping("/entreprises/{id}/prolongation")
    @Operation(summary = "Prolonge l'echeance (essai compris) sans paiement")
    public AbonnementService.AbonnementVue prolonger(@PathVariable Long id, @RequestParam int jours) {
        return abonnements.prolonger(id, jours);
    }

    // ---------------------------------------------------------- formules

    @GetMapping("/formules")
    public List<FormuleService.FormuleVue> formules() {
        return formulesAbonnement.formules(false);
    }

    @PostMapping("/formules")
    public FormuleService.FormuleVue creerFormule(@Valid @RequestBody FormuleService.FormuleRequete r) {
        return formulesAbonnement.creerFormule(r);
    }

    @PutMapping("/formules/{id}")
    public FormuleService.FormuleVue modifierFormule(@PathVariable Long id,
                                                     @Valid @RequestBody FormuleService.FormuleRequete r) {
        return formulesAbonnement.modifierFormule(id, r);
    }

    @DeleteMapping("/formules/{id}")
    public void supprimerFormule(@PathVariable Long id) {
        formulesAbonnement.supprimerFormule(id);
    }

    // ----------------------------------------------------------- reglages

    @GetMapping("/parametres")
    public ParametresAbonnementService.ParametresVue parametres() {
        return parametresAbonnement.parametresVue();
    }

    @PutMapping("/parametres")
    public ParametresAbonnementService.ParametresVue modifierParametres(@Valid @RequestBody ParametresAbonnementService.ParametresRequete r) {
        return parametresAbonnement.modifierParametres(r);
    }

    @PostMapping("/devis")
    public DevisAbonnementService.Devis devis(@Valid @RequestBody DevisAbonnementService.DemandeDevis demande) {
        return devisAbonnement.devis(demande);
    }

    // --------------------------------------------------------- paiements

    @GetMapping("/paiements")
    public List<PaiementAbonnementService.PaiementVue> paiements() {
        return paiementsAbonnement.tousLesPaiements();
    }

    @PostMapping("/paiements/{id}/validation")
    @Operation(summary = "Valide un paiement declare : ouvre la periode et numerote la facture")
    public PaiementAbonnementService.PaiementVue valider(@PathVariable Long id, Authentication auth) {
        return paiementsAbonnement.valider(id, auth.getName());
    }

    @PostMapping("/paiements/{id}/rejet")
    public PaiementAbonnementService.PaiementVue rejeter(@PathVariable Long id, @RequestBody Rejet rejet, Authentication auth) {
        return paiementsAbonnement.rejeter(id, rejet.motif(), auth.getName());
    }

    @GetMapping("/paiements/{id}/preuve")
    public ResponseEntity<Resource> preuve(@PathVariable Long id) {
        return AbonnementController.fichier(preuves, preuves.paiementAvecPreuve(null, id));
    }
}
