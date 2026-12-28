package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.ReactionSortie;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Copie en cours telle que l'eleve la voit : questions, reponses deja donnees et etat.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PassationService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final IncidentCopieRepository incidents;
    private final EleveRepository eleves;
    private final StructureService structure;

    public record QuestionEleve(Long id, int numero, TypeQuestion type, String enonce, BigDecimal points,
                                Integer dureeSecondes, JsonNode contenu, String mediaNature) {
    }

    public record ReponseEnregistree(Long questionId, JsonNode valeur, String fichierNom, Instant reponduLe) {
    }

    public record Passation(Long copieId, Long examenId, String titre, String matiere, String consignes,
                            TypeExamen type, StatutCopie statut, Instant commenceeLe, Instant finPrevue,
                            Instant maintenant, int sorties, int sortiesTolerees, ReactionSortie reactionSortie,
                            boolean retourArriere, boolean pleinEcran, boolean bloquerCopier, boolean filigrane,
                            boolean camera, int cameraIntervalleSecondes, String eleve, String matricule,
                            List<QuestionEleve> questions, List<ReponseEnregistree> reponses,
                            /** Codes de prolongation du surveillant acceptes : copie hors ligne ou kit de salle. */
                            boolean codesProlongation) {
    }

    public record Etat(Long copieId, StatutCopie statut, int sorties, int sortiesTolerees, Instant finPrevue,
                       Instant maintenant, int acceptees, int refusees, boolean remiseTardive, String message) {
    }

    @Transactional(readOnly = true)
    public Passation reprendre(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        return passation(c, examens.findById(c.getExamenId()).orElseThrow(), eleve(eleveId));
    }

    Passation passation(Copie c, Examen x, Eleve e) {
        List<QuestionEleve> qs = questionsEleve(x, c.getOrdreQuestions(), c.getOrdreChoix());
        List<ReponseEnregistree> deja = reponses.findByCopieId(c.getId()).stream()
                .map(r -> new ReponseEnregistree(r.getQuestionId(), r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()),
                        r.getFichierNom(), r.getReponduLe()))
                .toList();
        Matiere m = structure.matiere(x.getMatiereId());
        return new Passation(c.getId(), x.getId(), x.getTitre(), m.getNom(), x.getConsignes(), x.getType(), c.getStatut(),
                c.getCommenceeLe(), c.getFinPrevue(), Instant.now(), c.getSorties(), x.getSortiesTolerees(),
                x.getReactionSortie(), x.isRetourArriere(), x.isPleinEcran(), x.isBloquerCopier(), x.isFiligrane(),
                x.isCamera(), x.getCameraIntervalleSecondes(), e.nomComplet(), e.getMatricule(), qs, deja,
                prolongeable(c, x));
    }

    /** Questions telles que l'eleve les voit, dans l'ordre tire pour lui (sans les bonnes reponses). */
    List<QuestionEleve> questionsEleve(Examen x, String ordreQuestions, String ordreChoixJson) {
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(x.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        JsonNode ordreChoix = ContenuQuestion.lire(ordreChoixJson);
        List<QuestionEleve> qs = new ArrayList<>();
        int numero = 1;
        for (String id : ContenuQuestion.listeDe(ContenuQuestion.lire(ordreQuestions))) {
            Question q = parId.get(Long.valueOf(id));
            if (q == null) {
                continue;
            }
            ObjectNode contenu = ContenuQuestion.pourEleve(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    ContenuQuestion.listeDe(ordreChoix.get(id)));
            qs.add(new QuestionEleve(q.getId(), numero++, q.getType(), q.getEnonce(), q.getPoints(), q.getDureeSecondes(),
                    contenu, MediaExamen.nature(q.getMediaNom())));
        }
        return qs;
    }

    /** Les codes ne valent que pour une copie commencee sans reseau ou passee sur un kit de salle. */
    boolean prolongeable(Copie c, Examen x) {
        return x.getOrigineId() != null || demarreeHorsLigne(c);
    }

    boolean demarreeHorsLigne(Copie c) {
        return c.getId() != null && incidents.existsByCopieIdAndCle(c.getId(), "demarrage-hors-ligne");
    }

    @Transactional(readOnly = true)
    public Etat etat(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        return etat(c, examens.findById(c.getExamenId()).orElseThrow(), 0, 0, null);
    }

    static Etat etat(Copie c, Examen x, int acceptees, int refusees, String message) {
        return new Etat(c.getId(), c.getStatut(), c.getSorties(), x.getSortiesTolerees(), c.getFinPrevue(), Instant.now(),
                acceptees, refusees, c.isRemiseTardive(), message);
    }

    Copie copie(Long eleveId, Long copieId) {
        return copies.findById(copieId).filter(c -> c.getEleveId().equals(eleveId))
                .orElseThrow(() -> new ResourceNotFoundException("Copie introuvable"));
    }

    Eleve eleve(Long id) {
        return eleves.findById(id).orElseThrow(ContexteEleveInterceptor.SessionEleveExpireeException::new);
    }

    static ObjectMapper json() {
        return JSON;
    }
}
