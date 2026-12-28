package tg.parcauto.api.presence;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.pointdevente.rapport.ExportRapport;
import tg.parcauto.api.pointdevente.rapport.Rapport;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/**
 * Gestion de presence : employes et PIN, lieux et bornes, horaire, journee et
 * historique. L'administrateur et le gerant voient tout ; le gestionnaire de
 * parc et le superviseur d'agence, les lieux dont ils sont responsables.
 */
@RestController
@RequestMapping("/api/presence")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.PRESENCE)
@Tag(name = "Presence - gestion")
public class PresenceController {

    private static final String GESTION = "hasAnyRole('ADMIN','GERANT','GESTIONNAIRE_PARC','SUPERVISEUR_AGENCE')";
    /**
     * Creer un employe, le modifier (date d'embauche, activation), regenerer son PIN et relier un
     * compte : administrateur et gerant seulement. Un responsable de lieu (parc, agence) suit les
     * pointages mais ne cree ni n'efface de presences.
     */
    private static final String ADMINISTRATION = "hasAnyRole('ADMIN','GERANT')";

    private final PhotoEmployeService photosEmploye;
    private final EmployePresenceService employesPresence;
    private final LieuPresenceService lieuxPresence;
    private final BornePresenceService bornesPresence;
    private final ReglagePresenceService reglagesPresence;
    private final JourPresenceService joursPresence;
    private final HistoriquePresenceService historiquesPresence;
    private final PointageManuelService pointagesManuels;
    private final CongesService conges;
    private final RapportPresenceService rapports;
    private final tg.parcauto.api.parametrage.SocieteService societe;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;

    // ------------------------------------------------------------- suivi

    @GetMapping("/jour")
    @PreAuthorize(GESTION)
    @Operation(summary = "Journee : arrivees, retards, absents")
    public JourPresenceService.Jour jour(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                     @RequestParam(required = false) Long lieuId,
                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        return joursPresence.jour(date == null ? LocalDate.now(PointageService.FUSEAU) : date, lieuId, p);
    }

    @GetMapping("/employes/{id}/historique")
    @PreAuthorize(GESTION)
    @Operation(summary = "Mois d'un employe, jour par jour, avec ses totaux")
    public HistoriquePresenceService.Historique historique(@PathVariable Long id, @RequestParam(required = false) String mois,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        return historiquesPresence.historique(id, mois == null || mois.isBlank() ? YearMonth.now(PointageService.FUSEAU) : YearMonth.parse(mois), p);
    }

    @PostMapping("/pointages")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Saisit l'arrivee d'un employe qui n'a pas pu pointer")
    public void pointerManuellement(@Valid @RequestBody PointageManuelService.PointageManuel r,
                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        pointagesManuels.pointerManuellement(r, p);
    }

    @DeleteMapping("/pointages/{id}")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Retire une arrivee saisie a la main ; un pointage de l'employe ne s'efface pas")
    public void supprimerManuel(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        pointagesManuels.supprimerManuel(id, p);
    }

    // ------------------------------------------------------------- conges et jours feries

    @GetMapping("/conges")
    @PreAuthorize(GESTION)
    @Operation(summary = "Conges et permissions qui touchent la periode")
    public List<CongesService.CongeReponse> conges(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        return conges.lister(du, au, p);
    }

    @PostMapping("/conges")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.CREATED)
    public CongesService.CongeReponse creerConge(@Valid @RequestBody CongesService.CongeRequete r,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        return conges.creer(r, p);
    }

    @PutMapping("/conges/{id}")
    @PreAuthorize(ADMINISTRATION)
    public CongesService.CongeReponse modifierConge(@PathVariable Long id, @Valid @RequestBody CongesService.CongeRequete r,
                                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        return conges.modifier(id, r, p);
    }

    @DeleteMapping("/conges/{id}")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerConge(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        conges.supprimer(id, p);
    }

    @GetMapping("/jours-feries")
    @PreAuthorize(GESTION)
    public List<CongesService.FerieReponse> feries(@RequestParam @Min(2000) @Max(2100) int annee) {
        return conges.feries(annee);
    }

    @PostMapping("/jours-feries")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CongesService.FerieReponse ajouterFerie(@Valid @RequestBody CongesService.FerieRequete r) {
        return conges.ajouterFerie(r);
    }

    @DeleteMapping("/jours-feries/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerFerie(@PathVariable Long id) {
        conges.supprimerFerie(id);
    }

    // ------------------------------------------------------------- rapports

    @GetMapping("/rapports/{type}")
    @PreAuthorize(GESTION)
    @Operation(summary = "Rapport de presence sur une periode")
    public Rapport rapport(@PathVariable RapportPresenceService.Type type,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                           @RequestParam(required = false) Long lieuId,
                           @AuthenticationPrincipal UtilisateurPrincipal p) {
        limiteur.exiger("rapport-presence:" + p.getId(), 30, java.time.Duration.ofMinutes(1),
                "Trop de rapports à la suite : patientez une minute");
        return rapports.rapport(type, du, au, lieuId, p);
    }

    @GetMapping("/rapports/{type}/export")
    @PreAuthorize(GESTION)
    @Operation(summary = "Meme rapport en Excel (xlsx), PDF ou CSV")
    public ResponseEntity<byte[]> exporterRapport(@PathVariable RapportPresenceService.Type type,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                  @RequestParam(required = false) Long lieuId,
                                                  @RequestParam(defaultValue = "xlsx") String format,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        Rapport r = rapport(type, du, au, lieuId, p);
        byte[] contenu = switch (format) {
            case "xlsx" -> ExportRapport.excel(r, PointageService.FUSEAU);
            case "pdf" -> ExportRapport.pdf(r, PointageService.FUSEAU, societe.entite().getNom());
            case "csv" -> ExportRapport.csv(r, PointageService.FUSEAU);
            default -> throw new BusinessException("Format d'export inconnu");
        };
        MediaType media = switch (format) {
            case "pdf" -> MediaType.APPLICATION_PDF;
            case "csv" -> new MediaType("text", "csv", StandardCharsets.UTF_8);
            default -> MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        };
        String nom = "presence-" + type.name().toLowerCase(Locale.ROOT).replace('_', '-') + "-" + du + "-" + au + "." + format;
        return ResponseEntity.ok()
                .contentType(media)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nom + "\"")
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(contenu);
    }

    // ------------------------------------------------------------- employes

    @GetMapping("/employes/{id}/photo")
    @PreAuthorize(GESTION)
    public PhotoEmployeService.Photo photo(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return photosEmploye.photo(id, p);
    }

    @PutMapping("/employes/{id}/photo")
    @PreAuthorize(ADMINISTRATION)
    @Operation(summary = "Remplace la photo de l'employe, ou la retire si elle est nulle")
    public PhotoEmployeService.Photo enregistrerPhoto(@PathVariable Long id, @Valid @RequestBody PhotoEmployeService.Photo r,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        return photosEmploye.enregistrerPhoto(id, r, p);
    }

    @GetMapping("/employes")
    @PreAuthorize(GESTION)
    public List<EmployePresenceService.EmployeReponse> employes(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return employesPresence.listerEmployes(p);
    }

    @GetMapping("/employes/{id}")
    @PreAuthorize(GESTION)
    public EmployePresenceService.EmployeReponse employe(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return employesPresence.employe(id, p);
    }

    @PostMapping("/employes")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cree un employe ; son PIN est rendu une seule fois")
    public EmployePresenceService.EmployeAvecPin creerEmploye(@Valid @RequestBody EmployePresenceService.EmployeRequete r,
                                                       @AuthenticationPrincipal UtilisateurPrincipal p) {
        return employesPresence.creerEmploye(r, p);
    }

    @PutMapping("/employes/{id}")
    @PreAuthorize(ADMINISTRATION)
    public EmployePresenceService.EmployeReponse modifierEmploye(@PathVariable Long id, @Valid @RequestBody EmployePresenceService.EmployeRequete r,
                                                          @AuthenticationPrincipal UtilisateurPrincipal p) {
        return employesPresence.modifierEmploye(id, r, p);
    }

    @PostMapping("/employes/{id}/pin")
    @PreAuthorize(ADMINISTRATION)
    @Operation(summary = "Donne un nouveau PIN a l'employe ; l'ancien ne marche plus")
    public EmployePresenceService.EmployeAvecPin reinitialiserPin(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return employesPresence.reinitialiserPin(id, p);
    }

    @GetMapping("/comptes-convertibles")
    @PreAuthorize(ADMINISTRATION)
    @Operation(summary = "Comptes utilisateurs pas encore relies a un employe")
    public List<EmployePresenceService.CompteConvertible> comptesConvertibles() {
        return employesPresence.comptesConvertibles();
    }

    // ------------------------------------------------------------- lieux et bornes

    @GetMapping("/responsables-possibles")
    @PreAuthorize(GESTION) // un responsable lit aussi les noms des responsables de ses lieux
    @Operation(summary = "Gestionnaires de parc et superviseurs d'agence, responsables possibles d'un lieu")
    public List<EmployePresenceService.CompteConvertible> responsablesPossibles() {
        return lieuxPresence.responsablesPossibles();
    }

    @GetMapping("/lieux")
    @PreAuthorize(GESTION)
    public List<LieuPresenceService.LieuReponse> lieux(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return lieuxPresence.listerLieux(p);
    }

    @PostMapping("/lieux")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.CREATED)
    public LieuPresenceService.LieuReponse creerLieu(@Valid @RequestBody LieuPresenceService.LieuRequete r) {
        return lieuxPresence.creerLieu(r);
    }

    @PutMapping("/lieux/{id}")
    @PreAuthorize(ADMINISTRATION)
    public LieuPresenceService.LieuReponse modifierLieu(@PathVariable Long id, @Valid @RequestBody LieuPresenceService.LieuRequete r) {
        return lieuxPresence.modifierLieu(id, r);
    }

    @PostMapping("/lieux/{id}/secret")
    @PreAuthorize(ADMINISTRATION)
    @Operation(summary = "Renouvelle le secret du code QR : les codes deja affiches ne marchent plus")
    public LieuPresenceService.LieuReponse renouvelerSecret(@PathVariable Long id) {
        return lieuxPresence.renouvelerSecret(id);
    }

    @PostMapping("/bornes")
    @PreAuthorize(ADMINISTRATION)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajoute une borne : un code a 6 chiffres a saisir sur la tablette")
    public LieuPresenceService.BorneReponse creerBorne(@Valid @RequestBody BornePresenceService.BorneRequete r) {
        return bornesPresence.creerBorne(r);
    }

    @PostMapping("/bornes/{id}/appairage")
    @PreAuthorize(ADMINISTRATION)
    @Operation(summary = "Nouveau code d'appairage : l'ancienne tablette est deconnectee")
    public LieuPresenceService.BorneReponse reappairer(@PathVariable Long id) {
        return bornesPresence.reappairer(id);
    }

    @PostMapping("/bornes/{id}/activation")
    @PreAuthorize(ADMINISTRATION)
    public LieuPresenceService.BorneReponse basculerBorne(@PathVariable Long id) {
        return bornesPresence.basculerBorne(id);
    }

    // ------------------------------------------------------------- horaire

    @GetMapping("/reglage")
    @PreAuthorize(GESTION)
    public ReglagePresenceService.ReglageReponse reglage() {
        return reglagesPresence.reglage();
    }

    @PutMapping("/reglage")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Horaire de l'entreprise : heure d'arrivee, tolerance, jours travailles, heure limite")
    public ReglagePresenceService.ReglageReponse modifierReglage(@Valid @RequestBody ReglagePresenceService.ReglageRequete r) {
        return reglagesPresence.modifierReglage(r);
    }
}
