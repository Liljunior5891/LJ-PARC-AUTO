package tg.parcauto.api.ecole;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SanctionRepository extends JpaRepository<Sanction, Long> {

    List<Sanction> findByEleveIdInOrderByDateSanctionDescIdDesc(Collection<Long> eleveIds);
    List<Sanction> findByEleveIdInAndDateSanctionBetween(Collection<Long> eleveIds, LocalDate du, LocalDate au);
}
