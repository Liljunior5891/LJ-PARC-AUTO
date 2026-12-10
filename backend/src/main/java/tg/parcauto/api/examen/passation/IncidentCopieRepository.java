package tg.parcauto.api.examen.passation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IncidentCopieRepository extends JpaRepository<IncidentCopie, Long> {

    List<IncidentCopie> findByCopieIdOrderBySurvenuLeAsc(Long copieId);

    boolean existsByCopieIdAndCle(Long copieId, String cle);

    boolean existsByCopieIdAndType(Long copieId, String type);

    @org.springframework.data.jpa.repository.Query("select i.copieId, count(i) from IncidentCopie i where i.copieId in :copies group by i.copieId")
    List<Object[]> compterParCopie(@org.springframework.data.repository.query.Param("copies") Collection<Long> copies);
}
