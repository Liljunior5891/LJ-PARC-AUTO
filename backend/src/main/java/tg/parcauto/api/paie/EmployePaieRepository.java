package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EmployePaieRepository extends JpaRepository<EmployePaie, Long> {

    List<EmployePaie> findAllByOrderByNomAscPrenomAsc();

    Optional<EmployePaie> findByUtilisateurId(Long utilisateurId);

    boolean existsByEmployePresenceId(Long employePresenceId);

    boolean existsByUtilisateurIdAndIdNot(Long utilisateurId, Long id);

    boolean existsByMatricule(String matricule);

}
