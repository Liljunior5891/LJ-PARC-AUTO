package tg.parcauto.api.comptabilite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ClotureComptaRepository extends JpaRepository<ClotureCompta, Long> {
    boolean existsByMois(String mois);

    Optional<ClotureCompta> findByMois(String mois);

    List<ClotureCompta> findAllByOrderByMoisAsc();
}
