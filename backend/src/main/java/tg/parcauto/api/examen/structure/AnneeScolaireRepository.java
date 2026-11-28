package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AnneeScolaireRepository extends JpaRepository<AnneeScolaire, Long> {

    List<AnneeScolaire> findByEtablissementIdOrderByDebutDesc(Long etablissementId);

    List<AnneeScolaire> findByEtablissementIdInOrderByDebutDesc(Collection<Long> etablissementIds);

    Optional<AnneeScolaire> findFirstByEtablissementIdAndCouranteTrue(Long etablissementId);
}
