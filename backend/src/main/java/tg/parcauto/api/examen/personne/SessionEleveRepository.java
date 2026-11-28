package tg.parcauto.api.examen.personne;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SessionEleveRepository extends JpaRepository<SessionEleve, Long> {

    Optional<SessionEleve> findByJetonEmpreinte(String jetonEmpreinte);

    void deleteByEleveId(Long eleveId);

    List<SessionEleve> findByEleveId(Long eleveId);
}
