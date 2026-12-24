package tg.parcauto.api.ecole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AbonnementEcoleRepository extends JpaRepository<AbonnementEcole, Long> {

    List<AbonnementEcole> findByInscriptionIdIn(Collection<Long> inscriptionIds);
    List<AbonnementEcole> findByServiceIdIn(Collection<Long> serviceIds);
}
