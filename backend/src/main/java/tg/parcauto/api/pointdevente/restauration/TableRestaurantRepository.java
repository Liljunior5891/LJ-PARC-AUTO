package tg.parcauto.api.pointdevente.restauration;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TableRestaurantRepository extends JpaRepository<TableRestaurant, Long> {

    @Query("select t from TableRestaurant t join fetch t.salle order by t.nom")
    List<TableRestaurant> toutes();

    /** Ouvrir, reunir ou reserver une table : un autre poste attend la fin de l'operation. */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TableRestaurant t where t.id = :id")
    Optional<TableRestaurant> verrouiller(@Param("id") Long id);

    boolean existsByNomIgnoreCase(String nom);

    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);
}
