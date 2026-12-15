package tg.parcauto.api.examen.passation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.io.IOException;
import java.net.URI;
import java.util.List;

/**
 * Kit de salle. Sur le serveur : reception des copies envoyees par un kit (jeton de salle, sans compte).
 * Sur le kit : import du paquet, etat des envois, envoi immediat et fichier de secours.
 */
@RestController
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@Tag(name = "Examen - kit de salle")
public class SalleExamenController {

    private static final String SURVEILLANCE = "hasAnyRole('ADMIN','SURVEILLANT','PROF')";

    private final SalleExamenService salle;
    private final KitSalleService kit;
    private final PerimetreExamen perimetre;

    // ---------------------------------------------------------------- sur le kit

    @GetMapping("/api/examen/salle")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Examens importes sur le kit et etat de l'envoi des copies")
    public List<KitSalleService.ExamenKit> liste(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return kit.liste(perimetre.de(p), p.getId());
    }

    @PostMapping(value = "/api/examen/salle/paquets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Importe sur le kit le paquet telecharge depuis le serveur")
    public KitSalleService.ExamenKit importer(@RequestPart("fichier") MultipartFile fichier,
                                              @AuthenticationPrincipal UtilisateurPrincipal p) throws IOException {
        return kit.importer(fichier.getBytes(), p.getId());
    }

    @PostMapping("/api/examen/salle/{id}/envoi")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Envoie tout de suite les copies du kit au serveur")
    public KitSalleService.ExamenKit envoyer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        kit.verifierAcces(id, perimetre.de(p), p.getId());
        kit.envoyer(id);
        return kit.vue(id);
    }

    @GetMapping("/api/examen/salle/{id}/pins")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Fiches de connexion au kit : matricule et PIN de salle de chaque eleve")
    public List<KitSalleService.PinEleve> pins(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        kit.verifierAcces(id, perimetre.de(p), p.getId());
        return kit.pins(id);
    }

    @GetMapping("/api/examen/salle/{id}/copies")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Fichier des copies du kit, a importer sur le serveur si le kit n'a pas internet")
    public ResponseEntity<byte[]> fichier(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p)
            throws IOException {
        kit.verifierAcces(id, perimetre.de(p), p.getId());
        SalleExamenService.EnvoiSalle envoi = kit.envoi(id, true);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"copies-salle-examen-" + envoi.examenId() + ".json\"")
                .cacheControl(CacheControl.noStore())
                .body(SalleExamenService.JSON.writeValueAsBytes(envoi));
    }

    public record AdresseEleves(String adresse, String svg) {
    }

    @GetMapping("/api/examen/salle/adresse")
    @PreAuthorize(SURVEILLANCE)
    @Operation(summary = "Adresse de l'espace eleve sur le Wi-Fi du kit, et son code QR")
    public AdresseEleves adresse(@org.springframework.web.bind.annotation.RequestParam String origine,
                                 @org.springframework.web.bind.annotation.RequestParam String code) {
        URI u;
        try {
            u = URI.create(origine);
        } catch (IllegalArgumentException ex) {
            u = null;
        }
        if (u == null || u.getHost() == null || !("http".equals(u.getScheme()) || "https".equals(u.getScheme()))
                || !code.matches("[A-Za-z0-9]{4,8}")) {
            throw new tg.parcauto.api.common.BusinessException("Adresse invalide");
        }
        String adresse = u.getScheme() + "://" + u.getAuthority() + "/eleve?code=" + code.toUpperCase(java.util.Locale.ROOT);
        return new AdresseEleves(adresse, tg.parcauto.api.pointdevente.restauration.qr.CodeQr.svg(adresse));
    }

    /** Reception sur le serveur : point public, le kit n'a pas de compte (jeton de salle). */
    @RestController
    @RequiredArgsConstructor
    @Tag(name = "Examen - kit de salle")
    public static class Reception {

        private final SalleExamenService salle;
        private final JdbcTemplate jdbc;

        @PostMapping("/api/public/examen-salle/{id}/copies")
        @Operation(summary = "Copies envoyees par un kit de salle (serveur)")
        public List<HorsLigneService.ResultatImport> recevoir(@PathVariable Long id,
                @RequestHeader(value = KitSalleService.EN_TETE_JETON, required = false) String jeton,
                @Valid @RequestBody SalleExamenService.EnvoiSalle envoi) {
            List<Long> entreprise = jdbc.queryForList("select entreprise_id from exa_examen where id = ?", Long.class, id);
            if (entreprise.isEmpty()) {
                throw new ResourceNotFoundException("Examen introuvable");
            }
            return ContexteEntreprise.pourEntreprise(entreprise.get(0), () -> salle.recevoir(id, jeton, envoi));
        }
    }
}
