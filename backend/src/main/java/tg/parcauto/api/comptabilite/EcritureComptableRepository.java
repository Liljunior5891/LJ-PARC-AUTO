package tg.parcauto.api.comptabilite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EcritureComptableRepository extends JpaRepository<EcritureComptable, Long> {
    List<EcritureComptable> findBySourceTypeAndSourceId(String sourceType, Long sourceId);

    @Query("select e from EcritureComptable e where e.dateEcriture between :du and :au order by e.dateEcriture, e.id")
    List<EcritureComptable> periode(@Param("du") LocalDate du, @Param("au") LocalDate au);
}
