package tg.parcauto.api.examen.personne;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EleveRepository extends JpaRepository<Eleve, Long> {

    List<Eleve> findByEtablissementIdOrderByNomAscPrenomAsc(Long etablissementId);

    List<Eleve> findByClasseIdInAndActifTrue(Collection<Long> classeIds);

    boolean existsByEtablissementIdAndMatriculeIgnoreCase(Long etablissementId, String matricule);

    Optional<Eleve> findByEtablissementIdAndMatriculeIgnoreCase(Long etablissementId, String matricule);

    long countByClasseIdAndActifTrue(Long classeId);
}
