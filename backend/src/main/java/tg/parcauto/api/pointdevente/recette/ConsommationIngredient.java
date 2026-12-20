package tg.parcauto.api.pointdevente.recette;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.lieu.LieuStock;
import tg.parcauto.api.pointdevente.stock.SortieLot;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Ce qu'un plat envoye en cuisine ({@code LIGNE_COMMANDE}) ou vendu au comptoir
 * ({@code VENTE}) a pris a un ingredient. Le manque a ete vendu sans etre en
 * stock : le gerant en est prevenu.
 */
@Entity
@Table(name = "pdv_consommation_ingredient")
@Getter
@Setter
@NoArgsConstructor
public class ConsommationIngredient extends BaseEntity {

    public enum Etat {
        UTILISEE,
        /** Plat annule alors que la preparation avait commence : l'ingredient est perdu. */
        PERDUE,
        /** Plat annule avant la preparation : l'ingredient est revenu en stock. */
        RENDUE
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plat_id", nullable = false)
    private Article plat;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Article ingredient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SortieLot.Source source;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lieu_id")
    private LieuStock lieu;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal manque = BigDecimal.ZERO;

    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal cout = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Etat etat = Etat.UTILISEE;

    @Column(name = "date_sortie", nullable = false)
    private Instant dateSortie;
}
