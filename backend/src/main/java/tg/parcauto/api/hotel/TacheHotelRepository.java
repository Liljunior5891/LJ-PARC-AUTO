package tg.parcauto.api.hotel;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TacheHotelRepository extends JpaRepository<TacheHotel, Long> {

    List<TacheHotel> findByStatutNotOrderByIdAsc(String statut);

    List<TacheHotel> findTop200ByStatutOrderByFaiteLeDesc(String statut);

    boolean existsByChambreIdAndTypeAndStatutNot(Long chambreId, String type, String statut);
}
