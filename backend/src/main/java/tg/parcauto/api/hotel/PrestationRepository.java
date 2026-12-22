package tg.parcauto.api.hotel;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrestationRepository extends JpaRepository<Prestation, Long> {

    List<Prestation> findAllByOrderByNomAsc();
}
