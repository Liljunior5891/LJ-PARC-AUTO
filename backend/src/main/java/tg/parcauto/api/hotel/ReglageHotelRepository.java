package tg.parcauto.api.hotel;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReglageHotelRepository extends JpaRepository<ReglageHotel, Long> {

    Optional<ReglageHotel> findFirstByOrderByIdAsc();
}
