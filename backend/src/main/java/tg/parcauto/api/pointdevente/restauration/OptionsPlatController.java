package tg.parcauto.api.pointdevente.restauration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;

import java.util.List;

/** Cuissons et supplements : reglage par le gerant, lecture a la prise de commande. */
@RestController
@ModuleRequis(value = ModuleApplicatif.POINT_DE_VENTE, variante = "RESTAURATION")
@RequestMapping("/api/pdv/restauration/options")
@RequiredArgsConstructor
@Tag(name = "Point de vente - options des plats")
public class OptionsPlatController {

    private final OptionsPlatService service;

    @GetMapping
    @PreAuthorize(Autorisations.PDV_SALLE)
    @Operation(summary = "Groupes d'options et leurs categories")
    public List<OptionsPlatService.Reponse> lister() {
        return service.lister();
    }

    @PostMapping
    @PreAuthorize(Autorisations.PDV_GESTION)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cree un groupe d'options")
    public OptionsPlatService.Reponse creer(@Valid @RequestBody OptionsPlatService.Requete requete) {
        return service.creer(requete);
    }

    @PutMapping("/{id}")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @Operation(summary = "Modifie un groupe d'options")
    public OptionsPlatService.Reponse modifier(@PathVariable Long id, @Valid @RequestBody OptionsPlatService.Requete requete) {
        return service.modifier(id, requete);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Autorisations.PDV_GESTION)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprime un groupe d'options ; les commandes prises gardent leurs choix")
    public void supprimer(@PathVariable Long id) {
        service.supprimer(id);
    }
}
