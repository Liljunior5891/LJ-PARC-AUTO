package tg.parcauto.api.examen.certificat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CertificatRepository extends JpaRepository<Certificat, Long> {

    List<Certificat> findByExamenId(Long examenId);

    Optional<Certificat> findByCopieId(Long copieId);

    List<Certificat> findByEleveIdAndRevoqueFalse(Long eleveId);

    boolean existsByCode(String code);
}
