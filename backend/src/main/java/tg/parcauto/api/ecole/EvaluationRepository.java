package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationRepository extends JpaRepository<Evaluation, Long> {

    List<Evaluation> findByClasseIdAndPeriodeIdOrderByDateEvaluationAscIdAsc(Long classeId, Long periodeId);
    List<Evaluation> findByClasseIdAndPeriodeIdIn(Long classeId, Collection<Long> periodeIds);
}
