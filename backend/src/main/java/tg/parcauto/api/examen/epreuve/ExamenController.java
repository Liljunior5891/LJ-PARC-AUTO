package tg.parcauto.api.examen.epreuve;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;
import java.util.Map;

/** Examens : reglages, questions, medias et publication. */
@RestController
@RequestMapping("/api/examen/examens")
@RequiredArgsConstructor
@ModuleRequis(ModuleApplicatif.EXAMEN)
@Tag(name = "Examen - examens")
public class ExamenController {

    /** Creer et modifier : administrateur et prof (dans ses cours, verifie par le service). */
    private static final String AUTEURS = "hasAnyRole('ADMIN','PROF')";

    private final ExamenService fichesExamen;
    private final QuestionExamenService questionsExamen;
    private final PerimetreExamen perimetre;

    @GetMapping
    public List<ExamenService.ExamenResume> lister(@RequestParam Long etablissementId,
                                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesExamen.lister(etablissementId, perimetre.de(p), p.getId());
    }

    @GetMapping("/{id}")
    public ExamenService.ExamenDetail detail(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesExamen.detail(id, perimetre.de(p), p.getId());
    }

    @GetMapping("/code-acces")
    @PreAuthorize(AUTEURS)
    @Operation(summary = "Propose un code d'acces tire au hasard")
    public Map<String, String> code() {
        return Map.of("code", fichesExamen.nouveauCode());
    }

    @PostMapping
    @PreAuthorize(AUTEURS)
    @ResponseStatus(HttpStatus.CREATED)
    public ExamenService.ExamenDetail creer(@Valid @RequestBody ExamenService.ExamenRequete r,
                                            @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesExamen.creer(r, perimetre.de(p), p.getId());
    }

    @PutMapping("/{id}")
    @PreAuthorize(AUTEURS)
    public ExamenService.ExamenDetail modifier(@PathVariable Long id, @Valid @RequestBody ExamenService.ExamenRequete r,
                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesExamen.modifier(id, r, perimetre.de(p), p.getId());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(AUTEURS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        fichesExamen.supprimer(id, perimetre.de(p), p.getId());
    }

    @PostMapping("/{id}/statut")
    @PreAuthorize(AUTEURS)
    @Operation(summary = "Publie, remet en brouillon, clot ou rouvre l'examen")
    public ExamenService.ExamenDetail statut(@PathVariable Long id, @RequestParam StatutExamen statut,
                                             @AuthenticationPrincipal UtilisateurPrincipal p) {
        return fichesExamen.changerStatut(id, statut, perimetre.de(p), p.getId());
    }

    // ------------------------------------------------------------- questions

    @PostMapping("/{id}/questions")
    @PreAuthorize(AUTEURS)
    @ResponseStatus(HttpStatus.CREATED)
    public QuestionExamenService.QuestionVue ajouterQuestion(@PathVariable Long id, @Valid @RequestBody QuestionExamenService.QuestionRequete r,
                                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        return questionsExamen.ajouterQuestion(id, r, perimetre.de(p), p.getId());
    }

    @PutMapping("/{id}/questions/{questionId}")
    @PreAuthorize(AUTEURS)
    public QuestionExamenService.QuestionVue modifierQuestion(@PathVariable Long id, @PathVariable Long questionId,
                                                      @Valid @RequestBody QuestionExamenService.QuestionRequete r,
                                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        return questionsExamen.modifierQuestion(id, questionId, r, perimetre.de(p), p.getId());
    }

    @DeleteMapping("/{id}/questions/{questionId}")
    @PreAuthorize(AUTEURS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerQuestion(@PathVariable Long id, @PathVariable Long questionId,
                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        questionsExamen.supprimerQuestion(id, questionId, perimetre.de(p), p.getId());
    }

    @PutMapping("/{id}/questions/ordre")
    @PreAuthorize(AUTEURS)
    public List<QuestionExamenService.QuestionVue> reordonner(@PathVariable Long id, @RequestBody List<Long> ordre,
                                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        return questionsExamen.reordonner(id, ordre, perimetre.de(p), p.getId());
    }

    @PostMapping(value = "/{id}/questions/{questionId}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(AUTEURS)
    @Operation(summary = "Joint une image, un son, une video ou un PDF a la question")
    public QuestionExamenService.QuestionVue joindreMedia(@PathVariable Long id, @PathVariable Long questionId,
                                                  @RequestPart("fichier") MultipartFile fichier,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        return questionsExamen.joindreMedia(id, questionId, fichier, perimetre.de(p), p.getId());
    }

    @DeleteMapping("/{id}/questions/{questionId}/media")
    @PreAuthorize(AUTEURS)
    public QuestionExamenService.QuestionVue retirerMedia(@PathVariable Long id, @PathVariable Long questionId,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        return questionsExamen.retirerMedia(id, questionId, perimetre.de(p), p.getId());
    }

    @GetMapping("/{id}/questions/{questionId}/media")
    public ResponseEntity<Resource> media(@PathVariable Long id, @PathVariable Long questionId,
                                          @AuthenticationPrincipal UtilisateurPrincipal p) {
        QuestionExamenService.Media m = questionsExamen.media(id, questionId, perimetre.de(p), p.getId());
        return MediaExamen.reponse(m.contenu(), m.nom());
    }
}
