package tg.parcauto.api.comptabilite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LigneEcritureRepository extends JpaRepository<LigneEcriture, Long> {
    @Query("""
            select l from LigneEcriture l join fetch l.ecriture e
            where e.dateEcriture between :du and :au order by e.dateEcriture, e.id, l.id""")
    List<LigneEcriture> periode(@Param("du") LocalDate du, @Param("au") LocalDate au);

    @Query("""
            select l.compte, sum(l.debit), sum(l.credit) from LigneEcriture l
            where l.ecriture.dateEcriture < :avant group by l.compte""")
    List<Object[]> soldesAvant(@Param("avant") LocalDate avant);


    @Query("""
            select l.compte, sum(l.debit), sum(l.credit) from LigneEcriture l
            where l.ecriture.dateEcriture between :du and :au group by l.compte""")
    List<Object[]> totaux(@Param("du") LocalDate du, @Param("au") LocalDate au);

    @Query("""
            select l from LigneEcriture l join fetch l.ecriture e
            where l.compte = :compte and e.dateEcriture between :du and :au order by e.dateEcriture, e.id, l.id""")
    List<LigneEcriture> duCompte(@Param("compte") String compte, @Param("du") LocalDate du, @Param("au") LocalDate au);

    @Query("""
            select l from LigneEcriture l join fetch l.ecriture e
            where l.compte like :prefixe and e.dateEcriture between :du and :au order by e.dateEcriture, e.id, l.id""")
    List<LigneEcriture> desComptes(@Param("prefixe") String prefixe, @Param("du") LocalDate du, @Param("au") LocalDate au);
}
