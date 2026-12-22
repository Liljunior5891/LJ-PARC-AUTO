package tg.parcauto.api.hotel;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaiementHotelRepository extends JpaRepository<PaiementHotel, Long> {

    List<PaiementHotel> findByReservationIdOrderByDatePaiementAscIdAsc(Long reservationId);

    List<PaiementHotel> findByReservationIdInAndStatut(java.util.Collection<Long> ids, String statut);

    List<PaiementHotel> findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(LocalDate du, LocalDate au);
}
