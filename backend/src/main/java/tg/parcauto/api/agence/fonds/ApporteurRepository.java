package tg.parcauto.api.agence.fonds;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApporteurRepository extends JpaRepository<Apporteur, Long> {

    List<Apporteur> findAllByOrderByNomAsc();

    boolean existsByNomIgnoreCase(String nom);

    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);
}
