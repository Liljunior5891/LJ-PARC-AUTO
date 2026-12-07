package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FinanceurCompteRepository extends JpaRepository<FinanceurCompte, Long> {

    List<FinanceurCompte> findByCompteIdOrderById(Long compteId);

    List<FinanceurCompte> findByAssocieId(Long associeId);

    List<FinanceurCompte> findByCompteIdInOrderById(java.util.Collection<Long> compteIds);
}
