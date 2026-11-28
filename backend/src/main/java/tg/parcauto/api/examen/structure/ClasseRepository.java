package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClasseRepository extends JpaRepository<Classe, Long> {

    List<Classe> findByEtablissementIdOrderByNomAsc(Long etablissementId);

    List<Classe> findByIdIn(Collection<Long> ids);
}
