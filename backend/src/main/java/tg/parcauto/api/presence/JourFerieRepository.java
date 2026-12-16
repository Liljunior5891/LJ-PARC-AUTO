package tg.parcauto.api.presence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface JourFerieRepository extends JpaRepository<JourFerie, Long> {

    List<JourFerie> findByJourBetweenOrderByJour(LocalDate du, LocalDate au);

    boolean existsByJour(LocalDate jour);
}
