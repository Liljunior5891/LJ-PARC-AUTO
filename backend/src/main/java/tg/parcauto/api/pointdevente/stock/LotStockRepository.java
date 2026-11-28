package tg.parcauto.api.pointdevente.stock;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LotStockRepository extends JpaRepository<LotStock, Long> {

    /** Lots encore entames d'un article, du plus ancien au plus recent : l'ordre de sortie. */
    @Query("""
            select l from LotStock l
            where l.article.id = :articleId and l.quantiteRestante > 0
            order by l.dateEntree asc, l.id asc
            """)
    List<LotStock> ouverts(@Param("articleId") Long articleId);

    /** Tous les lots d'un article, du plus recent au plus ancien, pour la fiche du produit. */
    List<LotStock> findTop100ByArticleIdOrderByDateEntreeDescIdDesc(Long articleId);
}
