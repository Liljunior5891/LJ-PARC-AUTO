package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PublicationBulletinRepository extends JpaRepository<PublicationBulletin, Long> {

    boolean existsByClasseIdAndPeriodeId(Long classeId, Long periodeId);
    List<PublicationBulletin> findByClasseIdIn(Collection<Long> classeIds);
    Optional<PublicationBulletin> findByClasseIdAndPeriodeId(Long classeId, Long periodeId);
}
