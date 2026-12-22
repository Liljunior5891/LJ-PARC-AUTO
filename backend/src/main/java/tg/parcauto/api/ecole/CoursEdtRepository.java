package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoursEdtRepository extends JpaRepository<CoursEdt, Long> {

    List<CoursEdt> findByClasseIdIn(Collection<Long> classeIds);
    List<CoursEdt> findByJour(int jour);
    List<CoursEdt> findByProfId(Long profId);
    List<CoursEdt> findBySalleId(Long salleId);
    List<CoursEdt> findByClasseId(Long classeId);
}
