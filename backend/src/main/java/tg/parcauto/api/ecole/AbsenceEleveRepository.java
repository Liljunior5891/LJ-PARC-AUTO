package tg.parcauto.api.ecole;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AbsenceEleveRepository extends JpaRepository<AbsenceEleve, Long> {

    List<AbsenceEleve> findByClasseIdAndDateAbsenceBetweenOrderByDateAbsenceDescIdDesc(Long classeId, LocalDate du, LocalDate au);
    List<AbsenceEleve> findByEleveIdInAndDateAbsenceBetween(Collection<Long> eleveIds, LocalDate du, LocalDate au);
    List<AbsenceEleve> findByClasseIdAndDateAbsenceAndHeureDebut(Long classeId, LocalDate date, LocalTime heureDebut);
    List<AbsenceEleve> findByEleveIdOrderByDateAbsenceDescIdDesc(Long eleveId);
}
