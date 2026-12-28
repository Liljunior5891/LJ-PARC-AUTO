package tg.parcauto.api.ecole;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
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
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Module Ecole, pour le personnel. La structure (etablissements, annees,
 * classes, matieres, profs, eleves) est celle de Nova Examen, sous /api/examen.
 */
@RestController
@RequestMapping("/api/ecole")
@RequiredArgsConstructor
@Validated
@ModuleRequis(ModuleApplicatif.ECOLE)
@PreAuthorize("hasAnyRole('ADMIN','PROF','SURVEILLANT','SECRETARIAT_ECOLE')")
@Tag(name = "Ecole")
public class EcoleController {

    private final AccesEcole acces;
    private final ReglagesEcoleService reglages;
    private final ScolariteService scolarite;
    private final NotesService notes;
    private final VieScolaireService vie;
    private final EmploiDuTempsService edt;
    private final CompteParentService comptesParents;
    private final BadgesService badges;
    private final tg.parcauto.api.examen.personne.PersonnesExamenService personnes;
    private final PerimetreExamen perimetre;

    // ------------------------------------------------------------- reglages

    @GetMapping("/reglages")
    public ReglagesEcoleService.Reglages reglages() {
        return reglages.lire();
    }

    @PutMapping("/reglages")
    public ReglagesEcoleService.Reglages modifierReglages(@Valid @RequestBody ReglagesEcoleService.Reglages r,
                                                          @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return reglages.modifier(r);
    }

    /** Cours (classe, matiere) du prof connecte : ce qu'il peut noter et appeler. */
    @GetMapping("/mes-cours")
    public java.util.Set<PerimetreExamen.Cours> mesCours(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return acces.coursDuProf(p);
    }

    /** Eleves d'un etablissement : toute l'ecole pour la direction, le secretariat et la surveillance ; ses classes pour un prof. */
    @GetMapping("/eleves")
    public List<tg.parcauto.api.examen.personne.PersonnesExamenService.EleveVue> eleves(@RequestParam Long etablissementId,
                                                                                    @RequestParam(required = false) Long classeId,
                                                                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        PerimetreExamen.Perimetre pe = acces.voitTout(p)
                ? new PerimetreExamen.Perimetre(true, false, false, false, null, Set.of(), Set.of(), Set.of())
                : perimetre.de(p);
        return personnes.eleves(etablissementId, classeId, pe);
    }

    // ------------------------------------------------------------- scolarite

    @GetMapping("/frais")
    public List<ScolariteService.FraisVue> frais(@RequestParam Long anneeId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.frais(anneeId);
    }

    @PostMapping("/frais")
    public ScolariteService.FraisVue creerFrais(@Valid @RequestBody ScolariteService.FraisRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return scolarite.enregistrerFrais(null, r);
    }

    @PutMapping("/frais/{id}")
    public ScolariteService.FraisVue modifierFrais(@PathVariable Long id, @Valid @RequestBody ScolariteService.FraisRequete r,
                                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return scolarite.enregistrerFrais(id, r);
    }

    @GetMapping("/inscriptions")
    public List<ScolariteService.InscriptionVue> inscriptions(@RequestParam Long anneeId, @RequestParam(required = false) Long classeId,
                                                              @RequestParam(required = false) String q,
                                                              @RequestParam(defaultValue = "false") boolean impayes,
                                                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.inscriptions(anneeId, classeId, q, impayes);
    }

    @GetMapping("/inscriptions/{id}")
    public ScolariteService.InscriptionVue inscription(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.inscription(id);
    }

    @PostMapping("/inscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public ScolariteService.InscriptionVue inscrire(@Valid @RequestBody ScolariteService.InscriptionRequete r,
                                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.inscrire(r);
    }

    @PutMapping("/inscriptions/{id}")
    public ScolariteService.InscriptionVue modifierInscription(@PathVariable Long id, @Valid @RequestBody ScolariteService.Modification r,
                                                               @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.modifier(id, r);
    }

    @DeleteMapping("/inscriptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void annulerInscription(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        scolarite.annuler(id);
    }

    @GetMapping("/inscriptions/{id}/paiements")
    public List<ScolariteService.PaiementVue> paiementsDe(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.paiementsDe(id);
    }

    @PostMapping("/paiements")
    @ResponseStatus(HttpStatus.CREATED)
    public ScolariteService.PaiementVue encaisser(@Valid @RequestBody ScolariteService.PaiementRequete r,
                                                  @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.encaisser(r, p.getNomComplet());
    }

    public record Motif(@NotBlank @Size(max = 255) String motif) {
    }

    @PostMapping("/paiements/{id}/annuler")
    public ScolariteService.PaiementVue annulerPaiement(@PathVariable Long id, @Valid @RequestBody Motif m,
                                                        @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return scolarite.annulerPaiement(id, m.motif(), p.getNomComplet());
    }

    @GetMapping("/paiements")
    public List<ScolariteService.PaiementVue> journal(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                      @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return scolarite.journal(du, au);
    }

    @PostMapping("/relances")
    public Map<String, Integer> relancer(@RequestParam Long anneeId, @RequestParam(required = false) Long classeId,
                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return Map.of("envoyes", scolarite.relancer(anneeId, classeId));
    }

    // ------------------------------------------------------------- notes

    @GetMapping("/evaluations")
    public List<NotesService.EvaluationVue> evaluations(@RequestParam Long classeId, @RequestParam Long periodeId,
                                                        @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return notes.evaluations(classeId, periodeId, matieresVisibles(p, classeId));
    }

    @PostMapping("/evaluations")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> creerEvaluation(@Valid @RequestBody NotesService.EvaluationRequete r,
                                             @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerCours(p, r.classeId(), r.matiereId());
        return Map.of("id", notes.creerEvaluation(r, p.getId(), p.getNomComplet()));
    }

    @PutMapping("/evaluations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierEvaluation(@PathVariable Long id, @Valid @RequestBody NotesService.EvaluationRequete r,
                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        exigerEvaluation(p, id);
        notes.modifierEvaluation(id, r);
    }

    @DeleteMapping("/evaluations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerEvaluation(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        exigerEvaluation(p, id);
        notes.supprimerEvaluation(id);
    }

    @GetMapping("/evaluations/{id}/notes")
    public NotesService.Saisie saisie(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        Evaluation e = notes.evaluation(id);
        if (!acces.voitTout(p)) {
            acces.exigerCours(p, e.getClasseId(), e.getMatiereId());
        }
        return notes.saisie(id);
    }

    @PutMapping("/evaluations/{id}/notes")
    public NotesService.Saisie enregistrerNotes(@PathVariable Long id, @RequestBody List<NotesService.@Valid LigneNote> lignes,
                                                @AuthenticationPrincipal UtilisateurPrincipal p) {
        exigerEvaluation(p, id);
        return notes.enregistrerNotes(id, lignes);
    }

    @PutMapping("/appreciations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apprecier(@Valid @RequestBody NotesService.AppreciationRequete r, @RequestParam Long classeId,
                          @AuthenticationPrincipal UtilisateurPrincipal p) {
        if (r.matiereId() == null) {
            acces.exigerAdmin(p);
        } else {
            acces.exigerCours(p, classeId, r.matiereId());
        }
        if (notes.inscrits(classeId).stream().noneMatch(e -> e.getId().equals(r.eleveId()))) {
            throw new tg.parcauto.api.common.BusinessException("Cet eleve n'est pas inscrit dans cette classe");
        }
        notes.apprecier(r);
    }

    @GetMapping("/bulletins")
    public NotesService.Synthese bulletins(@RequestParam Long classeId, @RequestParam Long periodeId,
                                           @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return notes.synthese(classeId, periodeId);
    }

    @PostMapping("/bulletins/publier")
    public Map<String, Integer> publier(@RequestParam Long classeId, @RequestParam Long periodeId,
                                        @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return Map.of("prevenus", notes.publier(classeId, periodeId, p.getNomComplet()));
    }

    @DeleteMapping("/bulletins/publier")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retirerPublication(@RequestParam Long classeId, @RequestParam Long periodeId,
                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        notes.retirerPublication(classeId, periodeId);
    }

    @PutMapping("/decisions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decider(@RequestParam Long classeId, @RequestBody List<NotesService.@Valid Decision> decisions,
                        @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        notes.decider(classeId, decisions);
    }

    @GetMapping("/ues")
    public List<NotesService.UeVue> ues(@RequestParam Long classeId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return notes.ues(classeId);
    }

    @PostMapping("/ues")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerUe(@Valid @RequestBody NotesService.UeRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        notes.enregistrerUe(null, r);
    }

    @PutMapping("/ues/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierUe(@PathVariable Long id, @Valid @RequestBody NotesService.UeRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        notes.enregistrerUe(id, r);
    }

    @DeleteMapping("/ues/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerUe(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        notes.supprimerUe(id);
    }

    // ------------------------------------------------------------- vie scolaire

    @GetMapping("/appel")
    public List<VieScolaireService.LigneFeuille> feuille(@RequestParam Long classeId,
                                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime heureDebut,
                                                         @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return vie.feuille(classeId, date, heureDebut);
    }

    @PostMapping("/appel")
    public Map<String, Integer> faireAppel(@Valid @RequestBody VieScolaireService.Appel r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, r.classeId());
        return Map.of("prevenus", vie.faireAppel(r, p.getNomComplet()));
    }

    @GetMapping("/absences")
    public List<VieScolaireService.AbsenceVue> absences(@RequestParam Long classeId,
                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                                                        @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return vie.absences(classeId, du, au);
    }

    @PutMapping("/absences/{id}")
    public VieScolaireService.AbsenceVue justifier(@PathVariable Long id, @Valid @RequestBody VieScolaireService.Justification r,
                                                   @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        return vie.justifier(id, r);
    }

    @GetMapping("/sanctions")
    public List<VieScolaireService.SanctionVue> sanctions(@RequestParam Long classeId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerClasse(p, classeId);
        return vie.sanctions(classeId);
    }

    @PostMapping("/sanctions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sanctionner(@Valid @RequestBody VieScolaireService.SanctionRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerVieScolaire(p);
        vie.sanctionner(r, p.getNomComplet());
    }

    @DeleteMapping("/sanctions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerSanction(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        vie.supprimerSanction(id);
    }

    // ------------------------------------------------------------- emploi du temps

    @GetMapping("/salles")
    public List<EmploiDuTempsService.SalleVue> salles(@RequestParam Long etablissementId) {
        return edt.salles(etablissementId);
    }

    @PostMapping("/salles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void creerSalle(@Valid @RequestBody EmploiDuTempsService.SalleRequete r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        edt.enregistrerSalle(null, r);
    }

    @PutMapping("/salles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifierSalle(@PathVariable Long id, @Valid @RequestBody EmploiDuTempsService.SalleRequete r,
                              @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        edt.enregistrerSalle(id, r);
    }

    /** Emploi du temps d'une classe, d'un prof ou d'une salle ; sans filtre, celui du prof connecte. */
    @GetMapping("/cours")
    public List<EmploiDuTempsService.CoursVue> cours(@RequestParam(required = false) Long classeId,
                                                     @RequestParam(required = false) Long profId,
                                                     @RequestParam(required = false) Long salleId,
                                                     @AuthenticationPrincipal UtilisateurPrincipal p) {
        if (classeId == null && profId == null && salleId == null) {
            profId = acces.profId(p);
        }
        return edt.cours(classeId, profId, salleId);
    }

    @PostMapping("/cours")
    public EmploiDuTempsService.CoursVue creerCours(@Valid @RequestBody EmploiDuTempsService.CoursRequete r,
                                                    @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return edt.enregistrerCours(null, r);
    }

    @PutMapping("/cours/{id}")
    public EmploiDuTempsService.CoursVue modifierCours(@PathVariable Long id, @Valid @RequestBody EmploiDuTempsService.CoursRequete r,
                                                       @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        return edt.enregistrerCours(id, r);
    }

    @DeleteMapping("/cours/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerCours(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        edt.supprimerCours(id);
    }

    // ------------------------------------------------------------- parents

    @GetMapping("/parents")
    public List<CompteParentService.CompteParent> comptesParents(@AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return comptesParents.comptes();
    }

    public record Telephone(@NotBlank @Size(max = 30) String telephone) {
    }

    @PostMapping("/parents/acces")
    public CompteParentService.Acces ouvrirParent(@Valid @RequestBody Telephone t, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return comptesParents.ouvrir(t.telephone());
    }

    @PostMapping("/parents/desactiver")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desactiverParent(@Valid @RequestBody Telephone t, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerAdmin(p);
        comptesParents.desactiver(t.telephone());
    }

    // ------------------------------------------------------------- badges

    @GetMapping("/badges")
    public BadgesService.Planche badges(@RequestParam Long etablissementId, @RequestParam BadgesService.Type type,
                                        @RequestParam(required = false) Long classeId, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return badges.planche(etablissementId, type, classeId);
    }

    @PutMapping("/badges/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void photoBadge(@Valid @RequestBody BadgesService.Photo r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        badges.enregistrerPhoto(r);
    }

    @PostMapping("/personnel")
    public BadgesService.Badge ajouterPersonnel(@Valid @RequestBody BadgesService.Personnel r, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return badges.enregistrerPersonnel(null, r);
    }

    @PutMapping("/personnel/{id}")
    public BadgesService.Badge modifierPersonnel(@PathVariable Long id, @Valid @RequestBody BadgesService.Personnel r,
                                                 @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        return badges.enregistrerPersonnel(id, r);
    }

    @DeleteMapping("/personnel/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retirerPersonnel(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal p) {
        acces.exigerScolarite(p);
        badges.retirerPersonnel(id);
    }

    // ------------------------------------------------------------- outils

    /** Le prof ne voit que les evaluations des matieres qu'il enseigne dans la classe. */
    private Set<Long> matieresVisibles(UtilisateurPrincipal p, Long classeId) {
        if (acces.voitTout(p)) {
            return null;
        }
        return acces.coursDuProf(p).stream().filter(c -> c.classeId().equals(classeId)).map(PerimetreExamen.Cours::matiereId)
                .collect(Collectors.toSet());
    }

    private void exigerEvaluation(UtilisateurPrincipal p, Long id) {
        Evaluation e = notes.evaluation(id);
        acces.exigerCours(p, e.getClasseId(), e.getMatiereId());
    }
}
