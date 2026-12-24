package tg.parcauto.api.ecole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface PointageEcoleRepository extends JpaRepository<PointageEcole, Long> {

    List<PointageEcole> findByEtablissementIdAndJourOrderByIdDesc(Long etablissementId, LocalDate jour);
    List<PointageEcole> findTop20ByEleveIdOrderByIdDesc(Long eleveId);
    List<PointageEcole> findByEleveIdAndJourOrderByIdDesc(Long eleveId, LocalDate jour);
    List<PointageEcole> findByUtilisateurIdAndJourOrderByIdDesc(Long utilisateurId, LocalDate jour);
    List<PointageEcole> findByBadgeIdAndJourOrderByIdDesc(Long badgeId, LocalDate jour);
}
