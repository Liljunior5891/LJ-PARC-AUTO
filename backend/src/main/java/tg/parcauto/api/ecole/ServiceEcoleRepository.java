package tg.parcauto.api.ecole;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ServiceEcoleRepository extends JpaRepository<ServiceEcole, Long> {

    List<ServiceEcole> findByEtablissementIdOrderByTypeAscNomAsc(Long etablissementId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from ServiceEcole x where x.id = :id")
    Optional<ServiceEcole> verrouiller(@Param("id") Long id);
}
