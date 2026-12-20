package tg.parcauto.api.pointdevente.recette;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface IngredientPlatRepository extends JpaRepository<IngredientPlat, Long> {

    @Query("select i from IngredientPlat i join fetch i.ingredient where i.plat.id in :plats order by i.id")
    List<IngredientPlat> desPlats(@Param("plats") Collection<Long> plats);

    boolean existsByPlatId(Long platId);

    /** Noms des plats dont la recette utilise cet ingredient. */
    @Query("select i.plat.nom from IngredientPlat i where i.ingredient.id = :ingredient order by i.plat.nom")
    List<String> platsAvec(@Param("ingredient") Long ingredient);
}
