package tg.parcauto.api.pointdevente.apport;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface ApportPdvRepository extends JpaRepository<ApportPdv, Long> {

    @Query("""
            select a from ApportPdv a
            where a.dateApport between :du and :au
            order by a.dateApport desc, a.id desc
            """)
    List<ApportPdv> periode(@Param("du") LocalDate du, @Param("au") LocalDate au);

    /** Apports valides versus une destination, du plus ancien au plus recent. */
    @Query("""
            select a from ApportPdv a
            where a.statut = tg.parcauto.api.pointdevente.apport.ApportPdv.Statut.VALIDE and a.destination = :destination
            order by a.dateApport asc, a.id asc
            """)
    List<ApportPdv> valides(@Param("destination") ApportPdv.Destination destination);

    /** Especes apportees au coffre d'un gerant, pour son solde. */
    @Query("""
            select coalesce(sum(a.montant), 0) from ApportPdv a
            where a.statut = tg.parcauto.api.pointdevente.apport.ApportPdv.Statut.VALIDE
              and a.destination = tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.COFFRE and a.coffreId = :gerantId
            """)
    BigDecimal entreDansCoffre(@Param("gerantId") Long gerantId);

    @Query("""
            select coalesce(sum(a.montant), 0) from ApportPdv a
            where a.statut = tg.parcauto.api.pointdevente.apport.ApportPdv.Statut.VALIDE
              and a.destination = tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.BANQUE
            """)
    BigDecimal totalBanque();

    /** Apports valides destines a un compte special, du plus ancien au plus recent. */
    @Query("""
            select a from ApportPdv a
            where a.statut = tg.parcauto.api.pointdevente.apport.ApportPdv.Statut.VALIDE and a.compteSpecialId = :compteId
            order by a.dateApport asc, a.id asc
            """)
    List<ApportPdv> versCompteSpecial(@Param("compteId") Long compteId);
}
