package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CotisationPaieRepository extends JpaRepository<CotisationPaie, Long> {

    List<CotisationPaie> findAllByOrderByOrdreAscIdAsc();
}
