package tg.parcauto.api.pointdevente.recette;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tg.parcauto.api.pointdevente.stock.SortieLot;

import java.time.Instant;
import java.util.List;

public interface ConsommationIngredientRepository extends JpaRepository<ConsommationIngredient, Long> {

    @Query("""
            select c from ConsommationIngredient c join fetch c.ingredient
            where c.source = :source and c.sourceId = :sourceId
              and c.etat = tg.parcauto.api.pointdevente.recette.ConsommationIngredient.Etat.UTILISEE
            order by c.id
            """)
    List<ConsommationIngredient> utilisees(@Param("source") SortieLot.Source source, @Param("sourceId") Long sourceId);

    /** [ingredientId, nom, unite, quantite manquante, derniere vente] des ingredients vendus sans etre en stock. */
    @Query("""
            select i.id, i.nom, i.unite, sum(c.manque), max(c.dateSortie) from ConsommationIngredient c join c.ingredient i
            where c.manque > 0 and c.dateSortie >= :depuis
              and c.etat <> tg.parcauto.api.pointdevente.recette.ConsommationIngredient.Etat.RENDUE
            group by i.id, i.nom, i.unite
            """)
    List<Object[]> manques(@Param("depuis") Instant depuis);

    /** [ingredientId, quantite, manque, cout] utilise par les plats vendus de la periode (annules exclus). */
    @Query("""
            select c.ingredient.id, sum(c.quantite), sum(c.manque), sum(c.cout) from ConsommationIngredient c
            where c.dateSortie >= :debut and c.dateSortie < :fin
              and c.etat = tg.parcauto.api.pointdevente.recette.ConsommationIngredient.Etat.UTILISEE
            group by c.ingredient.id
            """)
    List<Object[]> parIngredient(@Param("debut") Instant debut, @Param("fin") Instant fin);
}
