package tg.parcauto.api.ecole;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PreinscriptionRepository extends JpaRepository<Preinscription, Long> {

    List<Preinscription> findByEtablissementIdOrderByIdDesc(Long etablissementId);
    long countByEtablissementIdAndStatut(Long etablissementId, String statut);
    boolean existsByClasseIdAndTelephoneParentAndNomIgnoreCaseAndPrenomIgnoreCaseAndStatut(Long classeId, String telephone, String nom, String prenom, String statut);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from Preinscription x where x.id = :id")
    Optional<Preinscription> verrouiller(@Param("id") Long id);
}
