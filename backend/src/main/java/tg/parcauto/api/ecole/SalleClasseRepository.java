package tg.parcauto.api.ecole;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalleClasseRepository extends JpaRepository<SalleClasse, Long> {

    List<SalleClasse> findByEtablissementIdOrderByNomAsc(Long etablissementId);
}
