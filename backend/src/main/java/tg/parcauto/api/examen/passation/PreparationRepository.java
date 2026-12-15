package tg.parcauto.api.examen.passation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PreparationRepository extends JpaRepository<Preparation, Long> {

    Optional<Preparation> findByExamenIdAndEleveId(Long examenId, Long eleveId);

    long countByExamenId(Long examenId);

    @org.springframework.data.jpa.repository.Modifying
    void deleteByExamenId(Long examenId);
}
