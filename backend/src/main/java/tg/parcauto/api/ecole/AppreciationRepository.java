package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppreciationRepository extends JpaRepository<Appreciation, Long> {

    List<Appreciation> findByPeriodeIdAndEleveIdIn(Long periodeId, Collection<Long> eleveIds);
}
