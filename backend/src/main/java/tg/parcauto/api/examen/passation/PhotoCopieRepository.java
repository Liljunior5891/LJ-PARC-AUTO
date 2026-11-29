package tg.parcauto.api.examen.passation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PhotoCopieRepository extends JpaRepository<PhotoCopie, Long> {

    List<PhotoCopie> findByCopieIdOrderByPriseLeAsc(Long copieId);

    Optional<PhotoCopie> findFirstByCopieIdOrderByPriseLeDesc(Long copieId);

    long countByCopieId(Long copieId);

    /** Derniere photo de chaque copie : [copieId, photoId]. */
    @Query("select p.copieId, max(p.id) from PhotoCopie p where p.copieId in :copies group by p.copieId")
    List<Object[]> dernieres(Collection<Long> copies);
}
