package tg.parcauto.api.hotel;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

import java.time.LocalDate;
import java.util.List;

/** Page publique de reservation de l'hotel ; l'entreprise vient du code (ContexteHotelInterceptor). */
@RestController
@RequestMapping("/api/public/hotel/{code}")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.HOTEL, publique = true)
@Tag(name = "Hotellerie - reservation en ligne")
public class HotelPublicController {

    private final EnLigneHotelService service;
    private final ReservationEnLigne enLigne;

    @GetMapping
    public EnLigneHotelService.Hotel hotel(@PathVariable String code) {
        return service.hotel();
    }

    @GetMapping("/disponibilites")
    public List<EnLigneHotelService.Offre> offres(@PathVariable String code,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate arrivee,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate depart,
                                                  @RequestParam(defaultValue = "1") int personnes) {
        return service.offres(arrivee, depart, Math.max(1, Math.min(personnes, 20)));
    }

    @PostMapping("/reservations")
    public EnLigneHotelService.Suivi reserver(@PathVariable String code, @Valid @RequestBody EnLigneHotelService.Demande d,
                                              HttpServletRequest requete) {
        return enLigne.reserver(d, requete.getRemoteAddr());
    }

    @GetMapping("/reservations/{jeton}")
    public EnLigneHotelService.Suivi suivi(@PathVariable String code, @PathVariable String jeton) {
        return enLigne.suivi(jeton);
    }
}
