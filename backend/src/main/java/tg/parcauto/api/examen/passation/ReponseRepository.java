package tg.parcauto.api.examen.passation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReponseRepository extends JpaRepository<Reponse, Long> {

    List<Reponse> findByCopieId(Long copieId);

    Optional<Reponse> findByCopieIdAndQuestionId(Long copieId, Long questionId);
}
