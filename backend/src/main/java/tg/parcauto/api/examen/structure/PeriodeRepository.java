package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PeriodeRepository extends JpaRepository<Periode, Long> {

    List<Periode> findByAnneeIdOrderByOrdreAsc(Long anneeId);

    List<Periode> findByAnneeIdInOrderByOrdreAsc(Collection<Long> anneeIds);
}
