package tg.parcauto.api.ecole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PiecePreinscriptionRepository extends JpaRepository<PiecePreinscription, Long> {

    List<PiecePreinscription> findByPreinscriptionIdInOrderByIdAsc(Collection<Long> ids);
}
