package tg.parcauto.api.examen.correction;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CorrectionRepository extends JpaRepository<Correction, Long> {

    List<Correction> findByCopieIdOrderByTourAsc(Long copieId);

    List<Correction> findByCopieIdIn(Collection<Long> copies);

    Optional<Correction> findByCopieIdAndTour(Long copieId, int tour);
}
