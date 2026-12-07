package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EcritureCompteRepository extends JpaRepository<EcritureCompte, Long> {

    List<EcritureCompte> findByCompteIdOrderByDateEcritureAscIdAsc(Long compteId);
}
