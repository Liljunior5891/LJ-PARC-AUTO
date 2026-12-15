package tg.parcauto.api.examen.epreuve;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExamenRepository extends JpaRepository<Examen, Long> {

    /** L'examen, verrouille jusqu'a la fin de la transaction (inscriptions simultanees a un concours). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from Examen e where e.id = :id")
    Optional<Examen> verrouiller(@org.springframework.data.repository.query.Param("id") Long id);

    List<Examen> findByEtablissementIdOrderByDebutDesc(Long etablissementId);

    List<Examen> findByAuteurIdOrderByDebutDesc(Long auteurId);

    List<Examen> findByStatutAndEtablissementId(StatutExamen statut, Long etablissementId);

    @org.springframework.data.jpa.repository.Query("select distinct e from Examen e join e.classes c "
            + "where c = :classeId and e.statut <> tg.parcauto.api.examen.epreuve.StatutExamen.BROUILLON order by e.debut desc")
    List<Examen> visiblesPourClasse(@org.springframework.data.repository.query.Param("classeId") Long classeId);

    /** Kit de salle : examen importe depuis le serveur. */
    Optional<Examen> findByOrigineId(Long origineId);

    List<Examen> findByOrigineIdNotNullOrderByDebutDesc();
}
