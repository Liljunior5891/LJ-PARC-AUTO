package tg.parcauto.api.ecole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface CahierTexteRepository extends JpaRepository<CahierTexte, Long> {

    List<CahierTexte> findByClasseIdAndDateCoursBetweenOrderByDateCoursDescIdDesc(Long classeId, LocalDate du, LocalDate au);
}
