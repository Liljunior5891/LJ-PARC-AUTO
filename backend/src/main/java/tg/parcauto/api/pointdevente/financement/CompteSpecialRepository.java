package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CompteSpecialRepository extends JpaRepository<CompteSpecial, Long> {

    List<CompteSpecial> findAllByOrderByNomAsc();

    boolean existsByNomIgnoreCase(String nom);

    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);
}
