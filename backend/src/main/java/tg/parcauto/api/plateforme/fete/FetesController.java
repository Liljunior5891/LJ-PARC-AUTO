package tg.parcauto.api.plateforme.fete;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.security.Autorisations;

import java.util.List;

/** Reglage des decors de fete par le super-administrateur. */
@RestController
@RequestMapping("/api/plateforme/fetes")
@PreAuthorize(Autorisations.PLATEFORME)
@RequiredArgsConstructor
@Tag(name = "Plateforme - Decors de fete")
public class FetesController {

    private final FetesService service;

    @GetMapping
    @Operation(summary = "Fetes, leur prochaine periode et leur reglage")
    public List<FetesService.Vue> liste() {
        return service.liste();
    }

    @PutMapping("/{fete}")
    @Operation(summary = "Active, desactive ou decale une fete")
    public List<FetesService.Vue> regler(@PathVariable Fete fete, @RequestBody FetesService.Reglage reglage) {
        return service.regler(fete, reglage);
    }
}
