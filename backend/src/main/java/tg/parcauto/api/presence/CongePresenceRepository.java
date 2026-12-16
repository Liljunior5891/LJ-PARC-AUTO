package tg.parcauto.api.presence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface CongePresenceRepository extends JpaRepository<CongePresence, Long> {

    /** Conges qui touchent la periode, meme en partie. */
    @Query("""
            select c from CongePresence c join fetch c.employe
            where c.du <= :au and c.au >= :du
            order by c.du desc, c.id desc
            """)
    List<CongePresence> periode(@Param("du") LocalDate du, @Param("au") LocalDate au);
}
