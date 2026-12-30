package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface RetraitCompteRepository extends JpaRepository<RetraitCompte, Long> {

    List<RetraitCompte> findByCompteIdOrderByDemandeLeDescIdDesc(Long compteId);

    List<RetraitCompte> findByStatutOrderByDemandeLeAsc(RetraitCompte.Statut statut);

    List<RetraitCompte> findByStatutAndDateVersementBetween(RetraitCompte.Statut statut, LocalDate du, LocalDate au);

    /** Retraits verses depuis une source (compte de l'entreprise ou coffres), du plus ancien au plus recent. */
    @Query("""
            select r from RetraitCompte r join fetch r.compte
            where r.statut = tg.parcauto.api.pointdevente.financement.RetraitCompte.Statut.VALIDE
              and r.source = :source and r.montant > 0
            order by r.traiteLe
            """)
    List<RetraitCompte> versesPar(@Param("source") RetraitCompte.Source source);

    /** Especes sorties du coffre d'un gerant pour des retraits verses. */
    @Query("""
            select coalesce(sum(r.montant), 0) from RetraitCompte r
            where r.coffreId = :gerant
              and r.source = tg.parcauto.api.pointdevente.financement.RetraitCompte.Source.COFFRE
              and r.statut = tg.parcauto.api.pointdevente.financement.RetraitCompte.Statut.VALIDE
            """)
    BigDecimal sortiDuCoffre(@Param("gerant") Long gerantId);
}
