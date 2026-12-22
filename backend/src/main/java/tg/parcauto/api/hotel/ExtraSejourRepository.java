package tg.parcauto.api.hotel;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExtraSejourRepository extends JpaRepository<ExtraSejour, Long> {

    List<ExtraSejour> findByReservationIdOrderByDateExtraAscIdAsc(Long reservationId);

    List<ExtraSejour> findByReservationIdInAndStatut(java.util.Collection<Long> ids, String statut);

    boolean existsByLocationIdAndStatut(Long locationId, String statut);
}
