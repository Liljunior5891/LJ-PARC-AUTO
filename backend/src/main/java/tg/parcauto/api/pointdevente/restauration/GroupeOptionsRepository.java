package tg.parcauto.api.pointdevente.restauration;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GroupeOptionsRepository extends JpaRepository<GroupeOptions, Long> {

    List<GroupeOptions> findAllByOrderByIdAsc();

    boolean existsByNomIgnoreCase(String nom);

    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);
}
