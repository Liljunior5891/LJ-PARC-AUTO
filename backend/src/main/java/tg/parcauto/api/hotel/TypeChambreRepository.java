package tg.parcauto.api.hotel;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TypeChambreRepository extends JpaRepository<TypeChambre, Long> {

    List<TypeChambre> findAllByOrderByPrixNuitAscNomAsc();
}
