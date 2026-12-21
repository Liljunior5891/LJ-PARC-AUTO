package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReglagePaieRepository extends JpaRepository<ReglagePaie, Long> {

    Optional<ReglagePaie> findFirstByOrderByIdAsc();
}
