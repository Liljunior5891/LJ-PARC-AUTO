package tg.parcauto.api.examen.bilan;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

/** Statistiques des examens et bulletins de notes. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@Tag(name = "Examen - bilans")
public class BilanController {

    private final StatistiquesService statistiques;
    private final BulletinService bulletins;
    private final PerimetreExamen perimetre;
    private final TableauDeBordExamenService tableau;

    @GetMapping("/tableau-de-bord")
    @PreAuthorize("hasAnyRole('ADMIN','PROF','SURVEILLANT','CORRECTEUR')")
    @Operation(summary = "Tableau de bord : examens proches, copies a corriger, resultats de ses classes")
    public TableauDeBordExamenService.TableauProf tableauDeBord(@RequestParam Long etablissementId,
                                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        PerimetreExamen.Perimetre pe = perimetre.de(p);
        if (!pe.tout() && !pe.etablissements().contains(etablissementId)) {
            throw new org.springframework.security.access.AccessDeniedException("Vous n'enseignez pas dans cet etablissement");
        }
        return tableau.prof(etablissementId, pe, p.getId());
    }

    @GetMapping("/examens/{id}/statistiques")
    // Le surveillant ne voit pas les notes.
    @PreAuthorize("hasAnyRole('ADMIN','PROF','CORRECTEUR')")
    @Operation(summary = "Repartition des notes, moyennes par classe et reussite par question")
    public StatistiquesService.Statistiques statistiques(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return statistiques.statistiques(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/bulletins")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Bulletin d'une classe pour une periode (sans periode : toute l'annee)")
    public BulletinService.Bulletin bulletin(@RequestParam Long classeId, @RequestParam(required = false) Long periodeId,
                                             @AuthenticationPrincipal UtilisateurPrincipal p) {
        bulletins.exigerClasse(perimetre.de(p), classeId);
        return bulletins.bulletin(classeId, periodeId);
    }

    @GetMapping("/bulletins/pdf")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Bulletins PDF de la classe (un par page), ou d'un seul eleve")
    public ResponseEntity<byte[]> pdf(@RequestParam Long classeId, @RequestParam(required = false) Long periodeId,
                                      @RequestParam(required = false) Long eleveId,
                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        bulletins.exigerClasse(perimetre.de(p), classeId);
        BulletinService.Bulletin b = bulletins.bulletin(classeId, periodeId);
        return pdf(PdfExamen.bulletins(b, eleveId), "bulletins-" + b.classe() + "-" + b.periode());
    }

    static ResponseEntity<byte[]> pdf(byte[] contenu, String nom) {
        String fichier = nom.replaceAll("[^A-Za-z0-9._-]+", "-") + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fichier).build().toString())
                .body(contenu);
    }

    /** Utilise par l'espace eleve (meme mise en forme). */
    public static ResponseEntity<byte[]> fichierPdf(byte[] contenu, String nom) {
        return pdf(contenu, nom);
    }

    @GetMapping("/bulletins/{classeId}/eleves/{eleveId}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    public ResponseEntity<byte[]> pdfEleve(@PathVariable Long classeId, @PathVariable Long eleveId,
                                           @RequestParam(required = false) Long periodeId,
                                           @AuthenticationPrincipal UtilisateurPrincipal p) {
        return pdf(classeId, periodeId, eleveId, p);
    }
}
