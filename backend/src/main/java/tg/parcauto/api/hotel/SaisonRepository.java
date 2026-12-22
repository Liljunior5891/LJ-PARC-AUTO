package tg.parcauto.api.hotel;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaisonRepository extends JpaRepository<Saison, Long> {

    List<Saison> findAllByOrderByDebutDesc();

    List<Saison> findByDebutLessThanEqualAndFinGreaterThanEqual(LocalDate fin, LocalDate debut);
}
