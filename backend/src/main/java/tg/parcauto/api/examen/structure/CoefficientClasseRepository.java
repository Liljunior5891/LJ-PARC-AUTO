package tg.parcauto.api.examen.structure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoefficientClasseRepository extends JpaRepository<CoefficientClasse, Long> {

    List<CoefficientClasse> findByClasseId(Long classeId);
}
