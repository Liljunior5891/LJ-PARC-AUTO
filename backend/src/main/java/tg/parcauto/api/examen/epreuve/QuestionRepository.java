package tg.parcauto.api.examen.epreuve;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    List<Question> findByExamenIdOrderByOrdreAsc(Long examenId);

    long countByExamenId(Long examenId);
}
