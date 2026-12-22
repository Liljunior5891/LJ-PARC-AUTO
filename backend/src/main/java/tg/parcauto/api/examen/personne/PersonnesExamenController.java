package tg.parcauto.api.examen.personne;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/** Profs et eleves de l'institution. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.EXAMEN, ouAussi = ModuleApplicatif.ECOLE)
@Tag(name = "Examen - profs et eleves")
public class PersonnesExamenController {

    private static final String ADMIN = "hasRole('ADMIN')";

    private final PersonnesExamenService service;
    private final PerimetreExamen perimetre;

    @GetMapping("/profs")
    @PreAuthorize(ADMIN)
    public List<PersonnesExamenService.ProfVue> profs() {
        return service.profs();
    }

    @GetMapping("/profs/comptes-libres")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Comptes au profil Professeur sans fiche, a relier")
    public List<PersonnesExamenService.CompteLibre> comptesLibres() {
        return service.comptesSansFiche();
    }

    @PostMapping("/profs")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cree le compte du prof (ou relie un compte existant), son domaine et ses cours")
    public PersonnesExamenService.ProfVue creerProf(@Valid @RequestBody PersonnesExamenService.ProfCreation r) {
        return service.creerProf(r);
    }

    @PutMapping("/profs/{id}")
    @PreAuthorize(ADMIN)
    public PersonnesExamenService.ProfVue modifierProf(@PathVariable Long id, @Valid @RequestBody PersonnesExamenService.ProfModification r) {
        return service.modifierProf(id, r);
    }

    @GetMapping("/eleves")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Eleves d'un etablissement ; le prof ne voit que ceux de ses classes")
    public List<PersonnesExamenService.EleveVue> eleves(@RequestParam Long etablissementId,
                                                  @RequestParam(required = false) Long classeId,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        return service.eleves(etablissementId, classeId, perimetre.de(p));
    }

    @PostMapping("/eleves")
    @PreAuthorize(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Inscrit un eleve ; son mot de passe provisoire est rendu une seule fois")
    public PersonnesExamenService.EleveAvecMotDePasse creerEleve(@Valid @RequestBody PersonnesExamenService.EleveRequete r) {
        return service.creerEleve(r);
    }

    @PutMapping("/eleves/{id}")
    @PreAuthorize(ADMIN)
    public PersonnesExamenService.EleveVue modifierEleve(@PathVariable Long id, @Valid @RequestBody PersonnesExamenService.EleveRequete r) {
        return service.modifierEleve(id, r);
    }

    @PostMapping("/eleves/{id}/mot-de-passe")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Nouveau mot de passe provisoire ; les sessions ouvertes de l'eleve sont fermees")
    public PersonnesExamenService.EleveAvecMotDePasse reinitialiser(@PathVariable Long id) {
        return service.reinitialiserMotDePasse(id);
    }
}
