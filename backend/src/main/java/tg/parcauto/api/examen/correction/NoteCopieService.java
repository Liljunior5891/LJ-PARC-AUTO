package tg.parcauto.api.examen.correction;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.Reponse;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Note de la copie, calculee a partir des corrections de chaque tour.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class NoteCopieService {

    private static final Set<EtatCorrection> EN_ATTENTE =
            Set.of(EtatCorrection.A_CORRIGER, EtatCorrection.SECOND_TOUR, EtatCorrection.ARBITRAGE);

    private final CorrectionRepository corrections;
    private final ListeCorrectionService listesCorrection;

    /** Etat de la copie et note finale d'apres ses corrections. */
    void recalculer(Copie c, Examen x, List<Question> qs, Map<Long, Reponse> parQuestion) {
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        Correction t1 = AttributionCorrectionService.tour(cs, 1);
        Correction t2 = AttributionCorrectionService.tour(cs, 2);
        Correction t3 = AttributionCorrectionService.tour(cs, 3);
        if (t3 != null && t3.isTerminee()) {
            appliquer(c, x, qs, parQuestion, t3, null);
            return;
        }
        if (!x.isDoubleCorrection()) {
            if (t1 != null && t1.isTerminee()) {
                appliquer(c, x, qs, parQuestion, t1, null);
            } else if (t1 != null) {
                enAttente(c, EtatCorrection.A_CORRIGER);
            }
            return;
        }
        boolean fini1 = t1 != null && t1.isTerminee();
        boolean fini2 = t2 != null && t2.isTerminee();
        if (fini1 && fini2) {
            BigDecimal total = listesCorrection.totalPoints(x.getId());
            BigDecimal ecart = total.signum() == 0 ? BigDecimal.ZERO
                    : t1.getTotal().subtract(t2.getTotal()).abs().multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP);
            if (ecart.compareTo(x.getEcartArbitrage()) > 0) {
                enAttente(c, EtatCorrection.ARBITRAGE);
            } else {
                appliquer(c, x, qs, parQuestion, t1, t2);
            }
        } else if (fini1 || fini2) {
            enAttente(c, EtatCorrection.SECOND_TOUR);
        } else if (t1 != null || t2 != null) {
            enAttente(c, EtatCorrection.A_CORRIGER);
        }
    }

    private static void enAttente(Copie c, EtatCorrection etat) {
        c.setEtatCorrection(etat);
        c.setACorriger(true);
        c.setNote(null);
    }

    /** Reporte sur les reponses les points retenus (une correction, ou la moyenne de deux) et calcule la note. */
    private void appliquer(Copie c, Examen x, List<Question> qs, Map<Long, Reponse> parQuestion, Correction a, Correction b) {
        JsonNode pa = ContenuQuestion.lire(a.getPoints());
        JsonNode pb = b == null ? null : ContenuQuestion.lire(b.getPoints());
        BigDecimal obtenus = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (Question q : qs) {
            total = total.add(q.getPoints());
            Reponse r = parQuestion.get(q.getId());
            String cle = String.valueOf(q.getId());
            BigDecimal pts = Objects.requireNonNullElse(FicheCorrectionService.valeur(pa.path(cle)), BigDecimal.ZERO);
            String commentaire = pa.path(cle).path("commentaire").asText(null);
            if (pb != null) {
                BigDecimal p2 = Objects.requireNonNullElse(FicheCorrectionService.valeur(pb.path(cle)), BigDecimal.ZERO);
                pts = pts.add(p2).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                String c2 = pb.path(cle).path("commentaire").asText(null);
                commentaire = Stream.of(commentaire, c2).filter(Objects::nonNull).collect(Collectors.joining(" / "));
                commentaire = commentaire.isEmpty() ? null : commentaire;
            }
            if (r != null) {
                r.setPoints(pts);
                r.setCorrigee(true);
                r.setCommentaire(commentaire);
            }
            obtenus = obtenus.add(pts);
        }
        c.setEtatCorrection(EtatCorrection.CORRIGEE);
        c.setACorriger(false);
        c.setNote(total.signum() == 0 ? null : obtenus.multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP));
    }

    static Set<EtatCorrection> enAttente() {
        return EN_ATTENTE;
    }
}
