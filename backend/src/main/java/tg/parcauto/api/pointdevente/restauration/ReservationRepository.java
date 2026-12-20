package tg.parcauto.api.pointdevente.restauration;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    @Query("select r from Reservation r join fetch r.table where r.dateHeure >= :debut and r.dateHeure < :fin "
            + "order by r.dateHeure, r.id")
    List<Reservation> entre(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** Reservations encore attendues d'une table, bornes exclues. */
    @Query("select r from Reservation r where r.table.id = :table and r.dateHeure > :debut and r.dateHeure < :fin "
            + "and r.statut = tg.parcauto.api.pointdevente.restauration.Reservation.Statut.PREVUE order by r.dateHeure")
    List<Reservation> attendues(@Param("table") Long table, @Param("debut") Instant debut, @Param("fin") Instant fin);

    boolean existsByTableIdAndStatutAndDateHeureAfter(Long tableId, Reservation.Statut statut, Instant date);
}
