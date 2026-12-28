package tg.parcauto.api.examen.correction;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.RenduReponse;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.Reponse;
import tg.parcauto.api.examen.passation.ReponseRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;

/**
 * Proposition de points par l'assistant, pour les reponses redigees.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SuggestionCorrectionService {

    private final org.springframework.transaction.PlatformTransactionManager transactions;
    private final ReponseRepository reponses;
    private final QuestionRepository questions;
    private final ExamenService fichesExamen;
    private final StructureService structure;
    private final tg.parcauto.api.examen.ia.AssistantCorrection assistant;
    private final AttributionCorrectionService attributions;

    /**
     * Suggestion de points et de commentaire pour une reponse redigee. Rien n'est
     * enregistre : le correcteur reprend ou non la suggestion. Seuls l'enonce, le
     * bareme, le corrige et la reponse partent vers l'IA (jamais le nom de l'eleve).
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public tg.parcauto.api.examen.ia.AssistantCorrection.Suggestion suggestion(Long copieId, Long questionId,
                                                                              PerimetreExamen.Perimetre pe, Long utilisateurId) {
        // Lecture dans une transaction courte : l'appel a l'IA (jusqu'a 3 minutes) ne garde aucune connexion.
        org.springframework.transaction.support.TransactionTemplate lecture =
                new org.springframework.transaction.support.TransactionTemplate(transactions);
        lecture.setReadOnly(true);
        DemandeIa d = lecture.execute(statut -> {
            Copie c = attributions.copieRemise(copieId);
            attributions.corrigeable(c.getExamenId(), pe, utilisateurId);
            if (!ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions())).contains(String.valueOf(questionId))) {
                throw new ResourceNotFoundException("Question introuvable");
            }
            Question q = questions.findById(questionId).orElseThrow(() -> new ResourceNotFoundException("Question introuvable"));
            if (q.getType().isAutomatique() || q.getType() == TypeQuestion.FICHIER) {
                throw new BusinessException("L'aide de l'IA porte sur les reponses redigees");
            }
            Reponse r = reponses.findByCopieIdAndQuestionId(copieId, questionId).orElse(null);
            String texte = r == null ? null : RenduReponse.eleve(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), null);
            if (texte == null || texte.isBlank()) {
                throw new BusinessException("L'eleve n'a pas repondu a cette question");
            }
            Examen x = fichesExamen.examen(c.getExamenId());
            return new DemandeIa(structure.matiere(x.getMatiereId()).getNom(), q.getEnonce(), q.getPoints(),
                    RenduReponse.attendue(q.getType(), ContenuQuestion.lire(q.getDonnees())), q.getExplication(), texte);
        });
        return assistant.suggerer(d.matiere(), d.enonce(), d.points(), d.attendue(), d.explication(), d.reponse());
    }

    /** Ce qui part vers l'IA, lu en base avant l'appel. */
    private record DemandeIa(String matiere, String enonce, BigDecimal points, String attendue, String explication,
                             String reponse) {
    }

    public boolean iaActive() {
        return assistant.active();
    }
}
