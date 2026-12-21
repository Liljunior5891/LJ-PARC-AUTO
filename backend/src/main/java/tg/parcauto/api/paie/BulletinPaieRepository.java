package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BulletinPaieRepository extends JpaRepository<BulletinPaie, Long> {

    List<BulletinPaie> findByMoisOrderByNomAsc(String mois);

    Optional<BulletinPaie> findByEmployeIdAndMois(Long employeId, String mois);

    List<BulletinPaie> findByEmployeIdAndStatutInOrderByMoisDesc(Long employeId, java.util.Collection<BulletinPaie.Statut> statuts);
}
