package tg.parcauto.api.comptabilite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TauxTvaRepository extends JpaRepository<TauxTva, Long> {
    List<TauxTva> findAllByOrderByDepuisDesc();
}
