package tg.parcauto.api.comptabilite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CompteComptableRepository extends JpaRepository<CompteComptable, Long> {
    List<CompteComptable> findAllByOrderByNumeroAsc();

    Optional<CompteComptable> findByNumero(String numero);

    boolean existsByNumero(String numero);
}
