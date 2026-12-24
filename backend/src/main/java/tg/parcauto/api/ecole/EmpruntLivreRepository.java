package tg.parcauto.api.ecole;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmpruntLivreRepository extends JpaRepository<EmpruntLivre, Long> {

    List<EmpruntLivre> findByLivreIdInOrderByIdDesc(Collection<Long> livreIds);
    long countByLivreIdAndRenduLeIsNull(Long livreId);
    boolean existsByLivreIdAndEleveIdAndRenduLeIsNull(Long livreId, Long eleveId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from EmpruntLivre x where x.id = :id")
    Optional<EmpruntLivre> verrouiller(@Param("id") Long id);
}
