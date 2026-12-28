package tg.parcauto.api.examen.correction;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.Reponse;
import tg.parcauto.api.examen.passation.ReponseRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Points donnes par un correcteur, enregistres copie par copie.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CorrectionService {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private final ReponseRepository reponses;
    private final QuestionRepository questions;
    private final CorrectionRepository corrections;
    private final PerimetreExamen perimetre;
    private final AttributionCorrectionService attributions;
    private final FicheCorrectionService fichesCorrection;
    private final NoteCopieService notesCopie;

    public record PointsSaisis(BigDecimal points, @Size(max = 5000) String commentaire) {
    }

    public record Saisie(@NotNull Integer tour, @NotNull Map<Long, @Valid PointsSaisis> points, boolean terminer) {
    }

    public FicheCorrectionService.FicheCorrection enregistrer(Long copieId, Saisie s, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = attributions.copieRemise(copieId);
        Examen x = attributions.corrigeable(c.getExamenId(), pe, utilisateurId);
        if (x.isNotesPubliees()) {
            throw new BusinessException("Les notes sont publiees : retirez la publication pour corriger");
        }
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        AttributionCorrectionService.Choix choix = AttributionCorrectionService.choisir(x, c, cs, utilisateurId, arbitre);
        if (choix.lectureSeule() != null) {
            throw new BusinessException(choix.lectureSeule());
        }
        if (s.tour() != choix.tour()) {
            throw new BusinessException("Cette copie vient de changer : rechargez-la");
        }
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(x.getId());
        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        ObjectNode stock = F.objectNode();
        BigDecimal total = BigDecimal.ZERO;
        int numero = 0;
        for (Question q : qs) {
            numero++;
            PointsSaisis p = s.points().get(q.getId());
            Reponse r = parQuestion.get(q.getId());
            BigDecimal pts;
            if (!FicheCorrectionService.repondu(r)) {
                pts = BigDecimal.ZERO;
            } else if (p == null || p.points() == null) {
                pts = q.getType().isAutomatique() && r.getPoints() != null ? r.getPoints() : null;
            } else {
                pts = p.points().setScale(2, RoundingMode.HALF_UP);
                if (pts.signum() < 0 || pts.compareTo(q.getPoints()) > 0) {
                    throw new BusinessException("Question " + numero + " : de 0 a " + q.getPoints().stripTrailingZeros()
                            .toPlainString() + " points");
                }
            }
            if (s.terminer() && pts == null) {
                throw new BusinessException("Notez la question " + numero + " avant de terminer");
            }
            ObjectNode n = F.objectNode();
            if (pts != null) {
                n.put("points", pts);
                total = total.add(pts);
            }
            String commentaire = p == null || p.commentaire() == null || p.commentaire().isBlank() ? null : p.commentaire().trim();
            if (commentaire != null) {
                n.put("commentaire", commentaire);
            }
            stock.set(String.valueOf(q.getId()), n);
        }
        Correction k = AttributionCorrectionService.tour(cs, choix.tour());
        if (k == null) {
            k = new Correction();
            k.setCopieId(c.getId());
            k.setTour(choix.tour());
        }
        k.setCorrecteurId(utilisateurId);
        k.setPoints(ContenuQuestion.ecrire(stock));
        k.setTotal(total);
        k.setTerminee(s.terminer());
        k.setTermineeLe(s.terminer() ? Instant.now() : null);
        corrections.saveAndFlush(k);
        notesCopie.recalculer(c, x, qs, parQuestion);
        return fichesCorrection.ouvrir(copieId, pe, utilisateurId);
    }
}
