package tg.parcauto.api.paie;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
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

import java.time.YearMonth;
import java.util.List;

/** Paie et RH : personnel, avances, bulletins du mois et reglages. Administrateur et responsable RH. */
@RestController
@RequestMapping("/api/paie")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.PAIE)
@PreAuthorize("hasAnyRole('ADMIN','RESPONSABLE_RH')")
@Tag(name = "Paie et RH")
public class PaieController {

    private final PaieService paie;
    private final BulletinPaieService bulletins;

    // ------------------------------------------------------------- personnel

    @GetMapping("/employes")
    public List<PaieService.EmployeReponse> employes() {
        return paie.lister();
    }

    @PostMapping("/employes")
    @ResponseStatus(HttpStatus.CREATED)
    public PaieService.EmployeReponse creer(@Valid @RequestBody PaieService.EmployeRequete r) {
        return paie.creer(r);
    }

    @PutMapping("/employes/{id}")
    public PaieService.EmployeReponse modifier(@PathVariable Long id, @Valid @RequestBody PaieService.EmployeRequete r) {
        return paie.modifier(id, r);
    }

    @GetMapping("/employes/fiches-presence")
    @Operation(summary = "Fiches de presence pas encore reliees a la paie")
    public List<PaieService.FichePresence> fichesPresence() {
        return paie.fichesPresenceLibres();
    }

    public record Import(@NotEmpty @Size(max = 500) List<Long> ids) {
    }

    @PostMapping("/employes/importer")
    @Operation(summary = "Cree les employes de la paie depuis des fiches de presence")
    public List<PaieService.EmployeReponse> importer(@Valid @RequestBody Import r) {
        return paie.importer(r.ids());
    }

    @GetMapping("/comptes")
    @Operation(summary = "Comptes a relier a un employe pour qu'il lise ses bulletins")
    public List<PaieService.Compte> comptes() {
        return paie.comptes();
    }

    // ------------------------------------------------------------- avances

    @GetMapping("/avances")
    public List<PaieService.AvanceReponse> avances() {
        return paie.avances();
    }

    @PostMapping("/avances")
    @ResponseStatus(HttpStatus.CREATED)
    public PaieService.AvanceReponse creerAvance(@Valid @RequestBody PaieService.AvanceRequete r) {
        return paie.creerAvance(r);
    }

    @DeleteMapping("/avances/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerAvance(@PathVariable Long id) {
        paie.supprimerAvance(id);
    }

    // ------------------------------------------------------------- bulletins

    @GetMapping("/mois/{mois}")
    @Operation(summary = "Bulletins du mois (AAAA-MM)")
    public BulletinPaieService.Mois mois(@PathVariable YearMonth mois) {
        return bulletins.mois(mois);
    }

    public record Preparation(int crees) {
    }

    @PostMapping("/mois/{mois}/preparer")
    @Operation(summary = "Cree les bulletins manquants du mois")
    public Preparation preparer(@PathVariable YearMonth mois) {
        return new Preparation(bulletins.preparer(mois));
    }

    @GetMapping("/bulletins/{id}")
    public BulletinPaieService.BulletinReponse bulletin(@PathVariable Long id) {
        return bulletins.lire(id);
    }

    @PutMapping("/bulletins/{id}/lignes")
    @Operation(summary = "Primes et retenues du mois d'un brouillon")
    public BulletinPaieService.BulletinReponse modifierLignes(@PathVariable Long id, @Valid @RequestBody BulletinPaieService.Lignes r) {
        return bulletins.modifier(id, r);
    }

    @PostMapping("/bulletins/{id}/recalculer")
    public BulletinPaieService.BulletinReponse recalculer(@PathVariable Long id) {
        return bulletins.recalculer(id);
    }

    @PostMapping("/bulletins/{id}/rouvrir")
    public BulletinPaieService.BulletinReponse rouvrir(@PathVariable Long id) {
        return bulletins.rouvrir(id);
    }

    @DeleteMapping("/bulletins/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long id) {
        bulletins.supprimer(id);
    }

    public record Nombre(int nombre) {
    }

    @PostMapping("/bulletins/valider")
    public Nombre valider(@Valid @RequestBody Import r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return new Nombre(bulletins.valider(r.ids(), p));
    }

    @PostMapping("/bulletins/payer")
    public Nombre payer(@Valid @RequestBody BulletinPaieService.Paiement r) {
        return new Nombre(bulletins.payer(r));
    }

    // ------------------------------------------------------------- reglages

    @GetMapping("/reglages")
    public PaieService.Reglages reglages() {
        return paie.reglages();
    }

    @PutMapping("/reglages")
    @PreAuthorize("hasRole('ADMIN')")
    public PaieService.Reglages enregistrer(@Valid @RequestBody PaieService.Reglages r) {
        return paie.enregistrer(r);
    }
}
