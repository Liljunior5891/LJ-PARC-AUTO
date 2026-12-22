package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FraisScolariteRepository extends JpaRepository<FraisScolarite, Long> {

    List<FraisScolarite> findByAnneeIdOrderByOrdreAscIdAsc(Long anneeId);
    List<FraisScolarite> findByAnneeIdInAndActifTrue(Collection<Long> anneeIds);
}
