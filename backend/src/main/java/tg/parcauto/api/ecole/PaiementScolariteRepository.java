package tg.parcauto.api.ecole;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaiementScolariteRepository extends JpaRepository<PaiementScolarite, Long> {

    List<PaiementScolarite> findByInscriptionIdOrderByDatePaiementAscIdAsc(Long inscriptionId);
    List<PaiementScolarite> findByInscriptionIdInAndStatut(Collection<Long> ids, String statut);
    List<PaiementScolarite> findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(LocalDate du, LocalDate au);
}
