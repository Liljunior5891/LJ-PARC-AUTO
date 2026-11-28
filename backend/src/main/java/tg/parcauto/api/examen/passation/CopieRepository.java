package tg.parcauto.api.examen.passation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CopieRepository extends JpaRepository<Copie, Long> {

    Optional<Copie> findByExamenIdAndEleveId(Long examenId, Long eleveId);

    List<Copie> findByExamenId(Long examenId);

    List<Copie> findByEleveId(Long eleveId);

    long countByExamenId(Long examenId);

    List<Copie> findByStatutNotAndFinPrevueBefore(StatutCopie statut, java.time.Instant limite);
}
