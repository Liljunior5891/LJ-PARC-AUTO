package tg.parcauto.api.hotel;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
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
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Module Hotellerie. L'administrateur regle tout ; la reception tient les
 * reservations, les sejours et leurs encaissements ; la gouvernante l'etat des
 * chambres, le menage et la maintenance.
 */
@RestController
@RequestMapping("/api/hotel")
@RequiredArgsConstructor
@Validated
@ModuleRequis(ModuleApplicatif.HOTEL)
@PreAuthorize("hasAnyRole('ADMIN','RECEPTIONNISTE','GOUVERNANTE')")
@Tag(name = "Hotellerie")
public class HotelController {

    private final ConfigurationHotelService config;
    private final TableauBordHotelService tableauBordHotel;
    private final DisponibiliteHotelService disponibilitesHotel;
    private final PlanningHotelService planningHotel;
    private final ReservationHotelService reservationsHotel;
    private final NoteSejourService notesSejour;
    private final EncaissementHotelService encaissementsHotel;
    private final SejoursService sejours;
    private final ExtraSejourService extrasSejour;
    private final MenageService menage;

    private static boolean a(UtilisateurPrincipal p, Role r) {
        return PerimetreExamen.a(p, r);
    }

    private static void admin(UtilisateurPrincipal p) {
        if (!a(p, Role.ADMIN)) {
            throw new AccessDeniedException("Reserve a l'administrateur");
        }
    }

    private static void reception(UtilisateurPrincipal p) {
        if (!a(p, Role.ADMIN) && !a(p, Role.RECEPTIONNISTE)) {
            throw new AccessDeniedException("Reserve a la reception");
        }
    }

    // ------------------------------------------------------------- configuration

    @GetMapping("/reglages")
    public ConfigurationHotelService.Reglages reglages() {
        return config.lire();
    }

    @PutMapping("/reglages")
    public ConfigurationHotelService.Reglages modifierReglages(@Valid @RequestBody ConfigurationHotelService.Reglages r,
                                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.modifier(r);
    }

    @GetMapping("/types")
    public List<ConfigurationHotelService.TypeVue> types() {
        return config.types();
    }

    @PostMapping("/types")
    public ConfigurationHotelService.TypeVue creerType(@Valid @RequestBody ConfigurationHotelService.TypeRequete r,
                                                       @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerType(null, r);
    }

    @PutMapping("/types/{id}")
    public ConfigurationHotelService.TypeVue modifierType(@PathVariable Long id, @Valid @RequestBody ConfigurationHotelService.TypeRequete r,
                                                          @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerType(id, r);
    }

    @DeleteMapping("/types/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerType(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        config.supprimerType(id);
    }

    @GetMapping("/saisons")
    public List<ConfigurationHotelService.SaisonVue> saisons() {
        return config.saisons();
    }

    @PostMapping("/saisons")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerSaison(@Valid @RequestBody ConfigurationHotelService.SaisonRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        config.enregistrerSaison(null, r);
    }

    @PutMapping("/saisons/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierSaison(@PathVariable Long id, @Valid @RequestBody ConfigurationHotelService.SaisonRequete r,
                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        config.enregistrerSaison(id, r);
    }

    @DeleteMapping("/saisons/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerSaison(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        config.supprimerSaison(id);
    }

    @GetMapping("/chambres")
    public List<ConfigurationHotelService.ChambreVue> chambres() {
        return config.chambres();
    }

    @PostMapping("/chambres")
    public ConfigurationHotelService.ChambreVue creerChambre(@Valid @RequestBody ConfigurationHotelService.ChambreRequete r,
                                                             @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerChambre(null, r);
    }

    @PutMapping("/chambres/{id}")
    public ConfigurationHotelService.ChambreVue modifierChambre(@PathVariable Long id,
                                                                @Valid @RequestBody ConfigurationHotelService.ChambreRequete r,
                                                                @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerChambre(id, r);
    }

    @GetMapping("/prestations")
    public List<Prestation> prestations() {
        return config.prestations();
    }

    @PostMapping("/prestations")
    public Prestation creerPrestation(@Valid @RequestBody ConfigurationHotelService.PrestationRequete r,
                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerPrestation(null, r);
    }

    @PutMapping("/prestations/{id}")
    public Prestation modifierPrestation(@PathVariable Long id, @Valid @RequestBody ConfigurationHotelService.PrestationRequete r,
                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return config.enregistrerPrestation(id, r);
    }

    // ------------------------------------------------------------- reception

    @GetMapping("/tableau-de-bord")
    public TableauBordHotelService.TableauBord tableauBord(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        borne(du, au, 400);
        return tableauBordHotel.tableauBord(du, au);
    }

    @GetMapping("/disponibilites")
    public List<DisponibiliteHotelService.TypeDisponible> disponibilites(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate arrivee,
                                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate depart,
                                                              @RequestParam(defaultValue = "1") int personnes,
                                                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return disponibilitesHotel.disponibilites(arrivee, depart, Math.max(1, personnes));
    }

    @GetMapping("/planning")
    public PlanningHotelService.Planning planning(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                            @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        borne(du, au, 62);
        return planningHotel.planning(du, au);
    }

    @GetMapping("/reservations")
    public List<PlanningHotelService.ReservationVue> reservations(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                            @RequestParam(defaultValue = "false") boolean actives,
                                                            @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        if (actives) {
            return planningHotel.actives();
        }
        if (du != null && au != null) {
            borne(du, au, 400);
        }
        return planningHotel.liste(du, au == null ? du : au);
    }

    @GetMapping("/reservations/{id}")
    public Map<String, Object> reservation(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return fiche(reservationsHotel.charger(id));
    }

    private Map<String, Object> fiche(ReservationHotel x) {
        return Map.of("reservation", planningHotel.vue(x), "folio", notesSejour.folio(x), "paiements", encaissementsHotel.paiementsDe(x.getId()));
    }

    /** Client qui se presente sans reservation : installe tout de suite. */
    @PostMapping("/client-present")
    public Map<String, Object> installer(@Valid @RequestBody SejoursService.ClientPresent c,
                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return fiche(sejours.installer(c, p.getNomComplet()));
    }

    @PostMapping("/reservations")
    public PlanningHotelService.ReservationVue reserver(@Valid @RequestBody ReservationHotelService.ReservationRequete r,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(reservationsHotel.creer(r, "RECEPTION"));
    }

    @PutMapping("/reservations/{id}")
    public PlanningHotelService.ReservationVue modifier(@PathVariable Long id, @Valid @RequestBody ReservationHotelService.ReservationRequete r,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(reservationsHotel.modifier(id, r));
    }

    public record Motif(@Size(max = 255) String motif) {
    }

    @PostMapping("/reservations/{id}/annuler")
    public PlanningHotelService.ReservationVue annuler(@PathVariable Long id, @Valid @RequestBody Motif m,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(reservationsHotel.annuler(id, m.motif()));
    }

    @PostMapping("/reservations/{id}/no-show")
    public PlanningHotelService.ReservationVue noShow(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(reservationsHotel.noShow(id));
    }

    @PostMapping("/reservations/{id}/arrivee")
    public PlanningHotelService.ReservationVue arriver(@PathVariable Long id, @Valid @RequestBody SejoursService.Arrivee a,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(sejours.arriver(id, a));
    }

    @PostMapping("/reservations/{id}/ajuster-depart")
    public PlanningHotelService.ReservationVue ajusterDepart(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(sejours.ajusterDepart(id));
    }

    @PostMapping("/reservations/{id}/depart")
    public PlanningHotelService.ReservationVue partir(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return planningHotel.vue(sejours.partir(id));
    }

    @PostMapping("/reservations/{id}/extras")
    public ExtraSejour ajouterExtra(@PathVariable Long id, @Valid @RequestBody ExtraSejourService.ExtraRequete r,
                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return extrasSejour.ajouterExtra(id, r, p.getNomComplet());
    }

    @DeleteMapping("/extras/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void annulerExtra(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        extrasSejour.annulerExtra(id);
    }

    @GetMapping("/locations-flotte")
    public List<ExtraSejourService.LocationFlotte> locationsFlotte(@AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return config.noteDeChambre() ? extrasSejour.locationsFlotte() : List.of();
    }

    @PostMapping("/reservations/{id}/paiements")
    public PaiementHotel encaisser(@PathVariable Long id, @Valid @RequestBody EncaissementHotelService.PaiementRequete r,
                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        return encaissementsHotel.encaisser(id, r, p.getNomComplet());
    }

    @PostMapping("/paiements/{id}/annuler")
    public PaiementHotel annulerPaiement(@PathVariable Long id, @Valid @RequestBody Motif m,
                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        admin(p);
        return encaissementsHotel.annulerPaiement(id, m.motif(), p.getNomComplet());
    }

    @GetMapping("/encaissements")
    public List<EncaissementHotelService.EncaissementVue> encaissements(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        reception(p);
        borne(du, au, 400);
        return encaissementsHotel.journal(du, au);
    }

    // ------------------------------------------------------------- menage

    @GetMapping("/menage")
    public List<MenageService.EtatChambre> tableauMenage() {
        return menage.tableau();
    }

    public record NouvelEtat(@jakarta.validation.constraints.NotBlank String etat) {
    }

    @PutMapping("/chambres/{id}/etat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changerEtat(@PathVariable Long id, @Valid @RequestBody NouvelEtat e, @AuthenticationPrincipal UtilisateurPrincipal p) {
        menage.changerEtat(id, e.etat(), p.getNomComplet());
    }

    @GetMapping("/taches")
    public List<MenageService.TacheVue> taches(@RequestParam(defaultValue = "false") boolean faites) {
        return menage.taches(faites);
    }

    @PostMapping("/taches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerTache(@Valid @RequestBody MenageService.TacheRequete r) {
        menage.creer(r);
    }

    public record Avancement(@jakarta.validation.constraints.NotBlank String statut, @Size(max = 150) String assignee) {
    }

    @PutMapping("/taches/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void avancer(@PathVariable Long id, @Valid @RequestBody Avancement a, @AuthenticationPrincipal UtilisateurPrincipal p) {
        menage.avancer(id, a.statut(), a.assignee(), p.getNomComplet());
    }

    private static void borne(LocalDate du, LocalDate au, int jours) {
        if (au.isBefore(du) || java.time.temporal.ChronoUnit.DAYS.between(du, au) > jours) {
            throw new tg.parcauto.api.common.BusinessException("Periode invalide (au plus " + jours + " jours)");
        }
    }
}
