package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AvancePaieRepository extends JpaRepository<AvancePaie, Long> {

    List<AvancePaie> findByMoisRetenueOrderByDateAvanceAsc(String moisRetenue);

    List<AvancePaie> findByEmployeIdAndMoisRetenue(Long employeId, String moisRetenue);

    List<AvancePaie> findAllByOrderByDateAvanceDescIdDesc();
}
