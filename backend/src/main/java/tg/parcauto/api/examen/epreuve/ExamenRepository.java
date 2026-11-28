package tg.parcauto.api.examen.epreuve;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExamenRepository extends JpaRepository<Examen, Long> {

    List<Examen> findByEtablissementIdOrderByDebutDesc(Long etablissementId);

    List<Examen> findByAuteurIdOrderByDebutDesc(Long auteurId);

    List<Examen> findByStatutAndEtablissementId(StatutExamen statut, Long etablissementId);

    @org.springframework.data.jpa.repository.Query("select distinct e from Examen e join e.classes c "
            + "where c = :classeId and e.statut <> tg.parcauto.api.examen.epreuve.StatutExamen.BROUILLON order by e.debut desc")
    List<Examen> visiblesPourClasse(@org.springframework.data.repository.query.Param("classeId") Long classeId);
}
