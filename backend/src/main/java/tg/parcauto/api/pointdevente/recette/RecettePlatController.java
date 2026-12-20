package tg.parcauto.api.pointdevente.recette;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;

import java.util.List;

/** Recettes des plats : elles donnent leur cout, donc leur marge ; reservees au gerant. */
@RestController
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@RequestMapping("/api/pdv/articles/{id}/recette")
@PreAuthorize(Autorisations.PDV_GESTION)
@RequiredArgsConstructor
@Tag(name = "Point de vente - recettes")
public class RecettePlatController {

    private final RecettePlatService service;

    @GetMapping
    @Operation(summary = "Ingredients du plat et leur dernier cout d'achat")
    public List<RecettePlatService.Ligne> lire(@PathVariable Long id) {
        return service.lire(id);
    }

    @PutMapping
    @Operation(summary = "Remplace la recette du plat ; une liste vide la retire")
    public List<RecettePlatService.Ligne> enregistrer(@PathVariable Long id, @Valid @RequestBody RecettePlatService.Requete requete) {
        return service.enregistrer(id, requete);
    }
}
