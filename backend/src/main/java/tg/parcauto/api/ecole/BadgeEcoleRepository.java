package tg.parcauto.api.ecole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BadgeEcoleRepository extends JpaRepository<BadgeEcole, Long> {

    List<BadgeEcole> findByEleveIdIn(Collection<Long> eleveIds);

    List<BadgeEcole> findByUtilisateurIdIn(Collection<Long> utilisateurIds);

    List<BadgeEcole> findByEtablissementIdAndActifTrueOrderByNomAsc(Long etablissementId);

    Optional<BadgeEcole> findByEleveId(Long eleveId);

    Optional<BadgeEcole> findByUtilisateurId(Long utilisateurId);
}
