package tg.parcauto.api.pointdevente.restauration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
import tg.parcauto.api.security.Autorisations;

import java.time.Instant;
import java.util.List;

/** Reservations de tables, prises meme caisse fermee. */
@RestController
@ModuleRequis(value = ModuleApplicatif.POINT_DE_VENTE, variante = "RESTAURATION")
@RequestMapping("/api/pdv/restauration/reservations")
@PreAuthorize(Autorisations.PDV_SALLE)
@RequiredArgsConstructor
@Tag(name = "Point de vente - reservations")
public class ReservationController {

    private final ReservationService service;

    @GetMapping
    @Operation(summary = "Reservations d'une periode, par heure")
    public List<ReservationService.Reponse> lister(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fin,
            @org.springframework.security.core.annotation.AuthenticationPrincipal tg.parcauto.api.security.UtilisateurPrincipal principal) {
        boolean gestionnaire = principal.getAuthorities().stream().anyMatch(a ->
                a.getAuthority().equals(tg.parcauto.api.security.Role.ADMIN.authority())
                        || a.getAuthority().equals(tg.parcauto.api.security.Role.GERANT.authority()));
        return service.lister(debut, fin, gestionnaire);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reserve une table")
    public ReservationService.Reponse creer(@Valid @RequestBody ReservationService.Requete requete) {
        return service.creer(requete);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifie une reservation attendue")
    public ReservationService.Reponse modifier(@PathVariable Long id, @Valid @RequestBody ReservationService.Requete requete) {
        return service.modifier(id, requete);
    }

    @PutMapping("/{id}/statut")
    @Operation(summary = "Client absent, reservation annulee ou remise en attente")
    public ReservationService.Reponse statut(@PathVariable Long id, @Valid @RequestBody ReservationService.Statut statut) {
        return service.changerStatut(id, statut.statut());
    }
}
