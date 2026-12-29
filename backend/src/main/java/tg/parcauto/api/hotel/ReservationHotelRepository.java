package tg.parcauto.api.hotel;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationHotelRepository extends JpaRepository<ReservationHotel, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from ReservationHotel r where r.id = :id")
    Optional<ReservationHotel> verrouiller(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Query("""
            select count(r) > 0 from ReservationHotel r where r.chambreId = :chambre and r.id <> :exclue
            and r.statut in ('EN_ATTENTE_PAIEMENT', 'CONFIRMEE', 'EN_COURS') and r.arrivee < :depart and r.depart > :arrivee""")
    boolean chevauche(@org.springframework.data.repository.query.Param("chambre") Long chambre, @org.springframework.data.repository.query.Param("exclue") Long exclue,
                      @org.springframework.data.repository.query.Param("arrivee") LocalDate arrivee, @org.springframework.data.repository.query.Param("depart") LocalDate depart);

    @org.springframework.data.jpa.repository.Query("""
            select r from ReservationHotel r where r.arrivee <= :au and r.depart >= :du
            and r.statut in ('EN_ATTENTE_PAIEMENT', 'CONFIRMEE', 'EN_COURS', 'TERMINEE') order by r.arrivee""")
    List<ReservationHotel> periode(@org.springframework.data.repository.query.Param("du") LocalDate du, @org.springframework.data.repository.query.Param("au") LocalDate au);

    List<ReservationHotel> findByStatutOrderByArriveeAsc(String statut);

    Optional<ReservationHotel> findFirstByChambreIdAndStatut(Long chambreId, String statut);

    List<ReservationHotel> findByStatutInOrderByArriveeAsc(java.util.Collection<String> statuts);

    List<ReservationHotel> findTop300ByOrderByArriveeDescIdDesc();

    List<ReservationHotel> findByArriveeBetweenOrderByArriveeDescIdDesc(LocalDate du, LocalDate au);

    Optional<ReservationHotel> findByJetonEmpreinte(String empreinte);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from ReservationHotel r where r.paygateIdentifiant = :identifiant")
    Optional<ReservationHotel> verrouillerPayGate(@org.springframework.data.repository.query.Param("identifiant") String identifiant);
}
