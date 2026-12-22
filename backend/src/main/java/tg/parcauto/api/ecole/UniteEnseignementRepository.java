package tg.parcauto.api.ecole;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UniteEnseignementRepository extends JpaRepository<UniteEnseignement, Long> {

    List<UniteEnseignement> findByClasseIdOrderByPeriodeOrdreAscCodeAsc(Long classeId);
}
