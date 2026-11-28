package tg.parcauto.api.agence.fonds;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ApportAgenceRepository extends JpaRepository<ApportAgence, Long> {

    List<ApportAgence> findByAgenceIdInOrderByDateApportDescIdDesc(Collection<Long> agenceIds);

    boolean existsByApporteurId(Long apporteurId);
}
