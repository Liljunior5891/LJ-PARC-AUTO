package tg.parcauto.api.ecole;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReglageEcoleRepository extends JpaRepository<ReglageEcole, Long> {

    Optional<ReglageEcole> findFirstByOrderByIdAsc();
}
