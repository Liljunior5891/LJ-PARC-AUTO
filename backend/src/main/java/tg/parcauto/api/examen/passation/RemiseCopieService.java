package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;

import java.time.Duration;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Remise de la copie, par l'eleve ou d'office, et note des questions automatiques.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RemiseCopieService {

    /** Laisse a un appareil hors ligne pour revenir avant la remise d'office. */
    static final Duration DELAI_SYNCHRONISATION = Duration.ofMinutes(30);

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final IncidentCopieRepository incidents;
    private final IncidentCopieService incidentsCopie;

    /** Remise d'office par le serveur (temps depasse depuis longtemps, eleve parti). */
    public void remettreDOffice(Long copieId) {
        Copie c = copies.findById(copieId).orElseThrow();
        if (c.getStatut() != StatutCopie.REMISE) {
            Examen x = examens.findById(c.getExamenId()).orElseThrow();
            // Copie deja remise par l'eleve puis reprise sans etre renvoyee : elle reste une remise volontaire.
            if (incidents.existsByCopieIdAndType(c.getId(), "REPRISE")) {
                remettre(c, x, false, "Copie reprise, renvoyee telle quelle a la fin du temps");
            } else {
                remettre(c, x, true, "Temps ecoule (remise par le serveur)");
            }
        }
    }

    void remettre(Copie c, Examen x, boolean auto, String motif) {
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(x.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal obtenus = BigDecimal.ZERO;
        boolean aCorriger = false;
        for (Question q : parId.values()) {
            total = total.add(q.getPoints());
            Reponse r = parQuestion.get(q.getId());
            if (!q.getType().isAutomatique()) {
                aCorriger |= r != null && (r.getValeur() != null || r.getFichierChemin() != null);
                continue;
            }
            BigDecimal points = ContenuQuestion.corriger(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    r == null || r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), q.getPoints());
            if (r != null) {
                r.setPoints(points);
                r.setCorrigee(true);
            }
            obtenus = obtenus.add(Objects.requireNonNullElse(points, BigDecimal.ZERO));
        }
        c.setPointsAuto(obtenus);
        c.setACorriger(aCorriger);
        c.setEtatCorrection(aCorriger ? EtatCorrection.A_CORRIGER : EtatCorrection.CORRIGEE);
        // Sans question a corriger a la main, la note est connue tout de suite (publiee plus tard par le prof).
        c.setNote(aCorriger || total.signum() == 0 ? null
                : obtenus.multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP));
        c.setStatut(StatutCopie.REMISE);
        c.setRemiseLe(Instant.now());
        c.setRemiseAuto(auto);
        c.setMotifRemise(motif);
        incidentsCopie.noter(c, "srv-remise-" + c.getRemiseLe().toEpochMilli(), "REMISE", c.getRemiseLe(), auto ? motif : "Remise par l'eleve");
    }
}
