package tg.parcauto.api.hotel;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChambreRepository extends JpaRepository<Chambre, Long> {

    List<Chambre> findAllByOrderByNumeroAsc();

    boolean existsByNumeroIgnoreCase(String numero);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Chambre c where c.id = :id")
    Optional<Chambre> verrouiller(@org.springframework.data.repository.query.Param("id") Long id);
}
