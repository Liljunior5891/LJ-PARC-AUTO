package tg.parcauto.api.pointdevente.stock;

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

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Quantite qu'une vente, une ligne de commande de table ou une sortie a prise a
 * un lot, a son cout : une annulation la remet dans ce meme lot. Sans lot, la
 * quantite a ete vendue au-dela du stock, au dernier cout connu.
 */
@Entity
@Table(name = "pdv_sortie_lot")
@Getter
@Setter
@NoArgsConstructor
public class SortieLot extends BaseEntity {

    public enum Source {
        VENTE, LIGNE_COMMANDE, MOUVEMENT
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lot_id")
    private LotStock lot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Source source;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    @Column(name = "cout_unitaire", precision = 18, scale = 4)
    private BigDecimal coutUnitaire;

    /**
     * Vendu sans lot alors que la marchandise viendra (vente sur arrivage) : la
     * prochaine entree couvre d'abord cette quantite au lieu d'ouvrir un lot neuf.
     */
    @Column(name = "a_couvrir", nullable = false)
    private boolean aCouvrir;

    @Column(name = "date_sortie", nullable = false)
    private Instant dateSortie;

    public BigDecimal cout() {
        return coutUnitaire == null ? BigDecimal.ZERO : coutUnitaire.multiply(quantite);
    }
}
