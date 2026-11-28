package tg.parcauto.api.examen.personne;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AffectationProfRepository extends JpaRepository<AffectationProf, Long> {

    List<AffectationProf> findByProfId(Long profId);

    List<AffectationProf> findByProfIdIn(Collection<Long> profIds);

    List<AffectationProf> findByClasseIdIn(Collection<Long> classeIds);
}
