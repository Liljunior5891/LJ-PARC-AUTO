package tg.parcauto.api.pointdevente.stock;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SortieLotRepository extends JpaRepository<SortieLot, Long> {

    /** Ce qu'une vente (ou une ligne de commande) a pris, du plus recent au plus ancien : l'ordre de remise. */
    @Query("""
            select s from SortieLot s left join fetch s.lot
            where s.source = :source and s.sourceId = :sourceId and (:articleId is null or s.article.id = :articleId)
            order by s.dateSortie desc, s.id desc
            """)
    List<SortieLot> deLaSource(@Param("source") SortieLot.Source source, @Param("sourceId") Long sourceId,
                               @Param("articleId") Long articleId);

    /** Ventes au-dela du stock en attente d'une entree, de la plus ancienne a la plus recente. */
    @Query("""
            select s from SortieLot s
            where s.article.id = :articleId and s.aCouvrir = true and s.lot is null
            order by s.dateSortie asc, s.id asc
            """)
    List<SortieLot> aCouvrir(@Param("articleId") Long articleId);
}
