package tg.parcauto.api.examen.correction;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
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
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

/** Correction a la main des copies et publication des notes. */
@RestController
@RequestMapping("/api/examen")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@PreAuthorize("hasAnyRole('ADMIN','PROF','CORRECTEUR')")
@Tag(name = "Examen - correction")
public class CorrectionController {

    private final ListeCorrectionService listesCorrection;
    private final FicheCorrectionService fichesCorrection;
    private final CorrectionService corrections;
    private final SuggestionCorrectionService suggestions;
    private final PublicationNotesService publications;
    private final PerimetreExamen perimetre;

    @GetMapping("/examens/{id}/correction")
    @Operation(summary = "Copies remises, etat de leur correction et tours de chaque correcteur")
    public ListeCorrectionService.ListeCorrection liste(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return listesCorrection.liste(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/correction/copies/{id}")
    @Operation(summary = "Copie a corriger : reponses, reponses attendues, points saisis")
    public FicheCorrectionService.FicheCorrection ouvrir(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesCorrection.ouvrir(id, perimetre.de(p), p.getId());
    }

    @PutMapping("/correction/copies/{id}")
    @Operation(summary = "Enregistre la correction (brouillon) ou la termine")
    public FicheCorrectionService.FicheCorrection enregistrer(@PathVariable Long id,
                                                         @Valid @RequestBody CorrectionService.Saisie s,
                                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        return corrections.enregistrer(id, s, perimetre.de(p), p.getId());
    }

    @GetMapping("/correction/copies/{id}/questions/{questionId}/fichier")
    public ResponseEntity<Resource> fichier(@PathVariable Long id, @PathVariable Long questionId,
                                            @AuthenticationPrincipal UtilisateurPrincipal p) {
        FicheCorrectionService.Fichier f = fichesCorrection.fichier(id, questionId, perimetre.de(p), p.getId());
        return MediaExamen.reponse(f.contenu(), f.nom());
    }

    @PostMapping("/correction/copies/{id}/questions/{questionId}/suggestion")
    @Operation(summary = "Suggestion de points et de commentaire par l'IA (rien n'est enregistre)")
    public tg.parcauto.api.examen.ia.AssistantCorrection.Suggestion suggestion(@PathVariable Long id, @PathVariable Long questionId,
                                                                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        return suggestions.suggestion(id, questionId, perimetre.de(p), p.getId());
    }

    @GetMapping("/correction/ia")
    @Operation(summary = "L'aide de l'IA est-elle configuree sur le serveur ?")
    public java.util.Map<String, Boolean> ia() {
        return java.util.Map.of("active", suggestions.iaActive());
    }

    @PostMapping("/examens/{id}/publication")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Publie les notes (toutes les copies corrigees) ; leve l'anonymat")
    public ListeCorrectionService.ListeCorrection publier(@PathVariable Long id,
                                                     @RequestBody(required = false) PublicationNotesService.Publication pub,
                                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        return publications.publier(id, pub, perimetre.de(p), p.getId());
    }

    @DeleteMapping("/examens/{id}/publication")
    @PreAuthorize("hasAnyRole('ADMIN','PROF')")
    @Operation(summary = "Retire la publication des notes")
    public ListeCorrectionService.ListeCorrection retirer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return publications.retirerPublication(id, perimetre.de(p), p.getId());
    }
}
