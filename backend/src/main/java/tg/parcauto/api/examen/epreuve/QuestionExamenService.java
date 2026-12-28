package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.parc.document.StockageFichierService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Questions d'un examen et leurs medias ; figees des qu'un eleve a compose.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class QuestionExamenService {

    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final PerimetreExamen perimetre;
    private final StockageFichierService stockage;
    private final ExamenService fichesExamen;

    public record QuestionVue(Long id, int ordre, TypeQuestion type, String enonce, BigDecimal points,
                              Integer dureeSecondes, JsonNode donnees, String explication, String mediaNom,
                              String mediaNature) {
    }

    public record QuestionRequete(@NotNull TypeQuestion type,
                                  @NotBlank @Size(max = 20_000) String enonce,
                                  @NotNull @DecimalMin("0") BigDecimal points,
                                  @Min(5) @Max(7200) Integer dureeSecondes,
                                  JsonNode donnees,
                                  @Size(max = 10_000) String explication) {
    }

    static QuestionVue vue(Question q, boolean avecReponses) {
        JsonNode d = ContenuQuestion.lire(q.getDonnees());
        if (!avecReponses) {
            d = ContenuQuestion.pourEleve(q.getType(), d, null);
        }
        return new QuestionVue(q.getId(), q.getOrdre(), q.getType(), q.getEnonce(), q.getPoints(), q.getDureeSecondes(),
                d, avecReponses ? q.getExplication() : null, q.getMediaNom(), MediaExamen.nature(q.getMediaNom()));
    }

    public QuestionVue ajouterQuestion(Long examenId, QuestionRequete r, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = modifiable(examenId, pe, utilisateurId);
        Question q = new Question();
        q.setExamenId(e.getId());
        q.setOrdre((int) questions.countByExamenId(examenId) + 1);
        remplir(q, r);
        return vue(questions.save(q), true);
    }

    public QuestionVue modifierQuestion(Long examenId, Long id, QuestionRequete r, PerimetreExamen.Perimetre pe,
                                        Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        remplir(q, r);
        return vue(q, true);
    }

    public void supprimerQuestion(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        stockage.supprimer(q.getMediaChemin());
        questions.delete(q);
        questions.flush();
        renumeroter(questions.findByExamenIdOrderByOrdreAsc(examenId));
    }

    /** Nouvel ordre : la liste complete des identifiants. */
    public List<QuestionVue> reordonner(Long examenId, List<Long> ordre, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(examenId).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        if (ordre == null || ordre.size() != parId.size() || !parId.keySet().containsAll(ordre)) {
            throw new BusinessException("Envoyez toutes les questions de l'examen, dans le nouvel ordre");
        }
        List<Question> rangees = ordre.stream().map(parId::get).toList();
        renumeroter(rangees);
        return rangees.stream().map(q -> vue(q, true)).toList();
    }

    private static void renumeroter(List<Question> liste) {
        for (int i = 0; i < liste.size(); i++) {
            liste.get(i).setOrdre(i + 1);
        }
    }

    public QuestionVue joindreMedia(Long examenId, Long id, MultipartFile fichier, PerimetreExamen.Perimetre pe,
                                    Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        String chemin = stockage.enregistrer(fichier, "examens/" + examenId, MediaExamen.EXTENSIONS_MEDIA);
        stockage.supprimer(q.getMediaChemin());
        q.setMediaChemin(chemin);
        q.setMediaNom(java.nio.file.Path.of(fichier.getOriginalFilename() == null ? "media"
                : fichier.getOriginalFilename()).getFileName().toString());
        return vue(q, true);
    }

    public QuestionVue retirerMedia(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        stockage.supprimer(q.getMediaChemin());
        q.setMediaChemin(null);
        q.setMediaNom(null);
        return vue(q, true);
    }

    @Transactional(readOnly = true)
    public Media media(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = fichesExamen.examen(examenId);
        if (!perimetre.voit(pe, e, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        Question q = question(examenId, id);
        if (q.getMediaChemin() == null) {
            throw new ResourceNotFoundException("Cette question n'a pas de media");
        }
        return new Media(stockage.charger(q.getMediaChemin()), q.getMediaNom());
    }

    public record Media(Resource contenu, String nom) {
    }

    private void remplir(Question q, QuestionRequete r) {
        q.setType(r.type());
        q.setEnonce(r.enonce().trim());
        q.setPoints(r.points());
        q.setDureeSecondes(r.dureeSecondes());
        q.setDonnees(ContenuQuestion.valider(r.type(), r.donnees()));
        q.setExplication(r.explication() == null || r.explication().isBlank() ? null : r.explication().trim());
    }

    private Examen modifiable(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = fichesExamen.examen(examenId);
        perimetre.exigerEcriture(pe, e, utilisateurId);
        if (copies.countByExamenId(examenId) > 0) {
            throw new BusinessException("Des eleves ont deja compose : les questions ne changent plus");
        }
        if (e.getOrigineId() != null) {
            throw new BusinessException("Examen importe depuis le serveur Nova : modifiez-le sur le serveur, "
                    + "puis importez a nouveau le paquet sur le kit");
        }
        if (fichesExamen.sujetTelecharge(e)) {
            throw new BusinessException("Le sujet a deja ete telecharge pour composer sans internet (eleves ou kit de salle) : "
                    + "les questions ne changent plus. Pour les modifier, annulez d'abord les sujets telecharges "
                    + "(suivi des copies, bouton « Sans internet »).");
        }
        if (e.getStatut() == StatutExamen.CLOS) {
            throw new BusinessException("Cet examen est clos");
        }
        return e;
    }

    private Question question(Long examenId, Long id) {
        return questions.findById(id).filter(q -> q.getExamenId().equals(examenId))
                .orElseThrow(() -> ResourceNotFoundException.of("Question", id));
    }
}
