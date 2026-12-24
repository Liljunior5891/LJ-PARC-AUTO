package tg.parcauto.api.ecole;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PaiementEcoleEnLigneRepository extends JpaRepository<PaiementEcoleEnLigne, Long> {

    Optional<PaiementEcoleEnLigne> findByIdentifiant(String identifiant);
    boolean existsByInscriptionIdAndStatut(Long inscriptionId, String statut);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from PaiementEcoleEnLigne x where x.identifiant = :identifiant")
    Optional<PaiementEcoleEnLigne> verrouiller(@Param("identifiant") String identifiant);
}
