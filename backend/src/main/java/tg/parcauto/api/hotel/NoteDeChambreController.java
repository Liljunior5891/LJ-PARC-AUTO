package tg.parcauto.api.hotel;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

/** Pour la caisse du point de vente : les chambres sur lesquelles une vente peut etre mise. */
@RestController
@RequestMapping("/api/pdv/note-de-chambre")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@PreAuthorize("hasAnyRole('ADMIN','GERANT','CAISSIER','SERVEUR')")
@Tag(name = "Hotellerie - note de chambre")
public class NoteDeChambreController {

    private final NoteDeChambre note;

    @GetMapping
    public NoteDeChambre.Etat etat() {
        return note.etat();
    }
}
