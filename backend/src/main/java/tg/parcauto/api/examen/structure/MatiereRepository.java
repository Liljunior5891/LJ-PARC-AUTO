package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MatiereRepository extends JpaRepository<Matiere, Long> {

    List<Matiere> findByEtablissementIdOrderByNomAsc(Long etablissementId);
}
