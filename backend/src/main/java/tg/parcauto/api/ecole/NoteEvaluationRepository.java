package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteEvaluationRepository extends JpaRepository<NoteEvaluation, Long> {

    List<NoteEvaluation> findByEvaluationIdIn(Collection<Long> evaluationIds);
    List<NoteEvaluation> findByEvaluationId(Long evaluationId);
}
