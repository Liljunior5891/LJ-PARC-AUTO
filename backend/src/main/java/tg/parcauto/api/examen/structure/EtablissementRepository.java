package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EtablissementRepository extends JpaRepository<Etablissement, Long> {

    List<Etablissement> findAllByOrderByNomAsc();

    boolean existsByNomIgnoreCase(String nom);

    java.util.Optional<Etablissement> findByCodePublic(String codePublic);
}
