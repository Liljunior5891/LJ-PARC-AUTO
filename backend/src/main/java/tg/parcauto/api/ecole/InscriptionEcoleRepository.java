package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InscriptionEcoleRepository extends JpaRepository<InscriptionEcole, Long> {

    List<InscriptionEcole> findByAnneeIdAndStatutNot(Long anneeId, String statut);
    List<InscriptionEcole> findByClasseIdAndStatut(Long classeId, String statut);
    List<InscriptionEcole> findByEleveIdOrderByIdDesc(Long eleveId);
    List<InscriptionEcole> findByEleveIdInAndStatut(Collection<Long> eleveIds, String statut);
    Optional<InscriptionEcole> findFirstByEleveIdAndAnneeIdAndStatutNot(Long eleveId, Long anneeId, String statut);
}
