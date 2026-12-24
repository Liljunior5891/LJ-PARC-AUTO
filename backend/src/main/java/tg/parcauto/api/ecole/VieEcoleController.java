package tg.parcauto.api.ecole;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Vie de l'ecole : pointage par badge, cahier de texte, cantine et transport, bibliotheque. */
@RestController
@RequestMapping("/api/ecole")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.ECOLE)
@PreAuthorize("hasAnyRole('ADMIN','PROF','SURVEILLANT','SECRETARIAT_ECOLE')")
@Tag(name = "Ecole - vie de l'etablissement")
public class VieEcoleController {

    private final AccesEcole acces;
    private final PointageEcoleService pointages;
    private final CahierTexteService cahier;
    private final ServicesEcoleService services;
    private final BibliothequeService bibliotheque;

    // ------------------------------------------------------------- pointage

    @PostMapping("/pointages")
    public PointageEcoleService.Passage pointer(@Valid @RequestBody PointageEcoleService.Lecture r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return pointages.pointer(r, p.getNomComplet());
    }

    @GetMapping("/pointages")
    public PointageEcoleService.Journee journee(@RequestParam Long etablissementId, @RequestParam(required = false) Long classeId,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour,
                                                @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return pointages.journee(etablissementId, jour, classeId);
    }

    @PostMapping("/pointages/absents")
    public Map<String, Integer> marquerAbsents(@RequestParam Long etablissementId, @RequestParam(required = false) Long classeId,
                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return Map.of("absents", pointages.marquerAbsents(etablissementId, classeId, p.getNomComplet()));
    }

    // ------------------------------------------------------------- cahier de texte

    @GetMapping("/cahier")
    public List<CahierTexteService.Vue> cahier(@RequestParam Long classeId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return cahier.lister(classeId, du, au);
    }

    @PostMapping("/cahier")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ajouterLecon(@Valid @RequestBody CahierTexteService.Requete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerCours(p, r.classeId(), r.matiereId());
        cahier.enregistrer(null, r, p.getNomComplet());
    }

    @PutMapping("/cahier/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierLecon(@PathVariable Long id, @Valid @RequestBody CahierTexteService.Requete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        exigerLecon(p, id);
        acces.exigerCours(p, r.classeId(), r.matiereId());
        cahier.enregistrer(id, r, p.getNomComplet());
    }

    @DeleteMapping("/cahier/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerLecon(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        exigerLecon(p, id);
        cahier.supprimer(id);
    }

    private void exigerLecon(UtilisateurPrincipal p, Long id) {
        CahierTexte c = cahier.charger(id);
        acces.exigerCours(p, c.getClasseId(), c.getMatiereId());
    }

    // ------------------------------------------------------------- cantine, transport, autres services

    @GetMapping("/services")
    public List<ServicesEcoleService.ServiceVue> services(@RequestParam Long etablissementId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return services.services(etablissementId);
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerService(@Valid @RequestBody ServicesEcoleService.ServiceRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        services.enregistrer(null, r);
    }

    @PutMapping("/services/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierService(@PathVariable Long id, @Valid @RequestBody ServicesEcoleService.ServiceRequete r,
                                @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        services.enregistrer(id, r);
    }

    @GetMapping("/services/{id}/abonnements")
    public List<ServicesEcoleService.AbonnementVue> abonnes(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return services.abonnes(id);
    }

    @PostMapping("/abonnements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void abonner(@Valid @RequestBody ServicesEcoleService.AbonnementRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        services.abonner(null, r);
    }

    @PutMapping("/abonnements/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierAbonnement(@PathVariable Long id, @Valid @RequestBody ServicesEcoleService.AbonnementRequete r,
                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        services.abonner(id, r);
    }

    @DeleteMapping("/abonnements/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerAbonnement(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        services.supprimer(id);
    }

    // ------------------------------------------------------------- bibliotheque

    @GetMapping("/livres")
    public List<BibliothequeService.LivreVue> livres(@RequestParam Long etablissementId) {
        return bibliotheque.livres(etablissementId);
    }

    @PostMapping("/livres")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerLivre(@Valid @RequestBody BibliothequeService.LivreRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        bibliotheque.enregistrer(null, r);
    }

    @PutMapping("/livres/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierLivre(@PathVariable Long id, @Valid @RequestBody BibliothequeService.LivreRequete r,
                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        bibliotheque.enregistrer(id, r);
    }

    @GetMapping("/emprunts")
    public List<BibliothequeService.EmpruntVue> emprunts(@RequestParam Long etablissementId, @RequestParam(defaultValue = "true") boolean enCours,
                                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return bibliotheque.emprunts(etablissementId, enCours);
    }

    @PostMapping("/emprunts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void preter(@Valid @RequestBody BibliothequeService.PretRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        bibliotheque.preter(r);
    }

    public record Retour(boolean perdu) {
    }

    @PostMapping("/emprunts/{id}/retour")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rendre(@PathVariable Long id, @RequestBody Retour r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        bibliotheque.rendre(id, r.perdu());
    }

    @PostMapping("/emprunts/rappels")
    public Map<String, Integer> rappeler(@RequestParam Long etablissementId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return Map.of("envoyes", bibliotheque.rappeler(etablissementId));
    }
}
