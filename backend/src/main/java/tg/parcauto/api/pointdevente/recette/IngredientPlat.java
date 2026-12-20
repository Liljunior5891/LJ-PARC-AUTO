package tg.parcauto.api.pointdevente.recette;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.pointdevente.catalogue.Article;

import java.math.BigDecimal;

/** Une ligne de recette : ce qu'un plat prend a un ingredient, dans l'unite de stock de celui-ci. */
@Entity
@Table(name = "pdv_ingredient_plat")
@Getter
@Setter
@NoArgsConstructor
public class IngredientPlat extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plat_id", nullable = false)
    private Article plat;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Article ingredient;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    public IngredientPlat(Article plat, Article ingredient, BigDecimal quantite) {
        this.plat = plat;
        this.ingredient = ingredient;
        this.quantite = quantite;
    }
}
