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
 * Couche de cout du stock pas encore vendu : une entree a son cout. Les ventes
 * prennent d'abord les lots les plus anciens (premier entre, premier sorti).
 * Les lots valent pour toute l'entreprise, quel que soit le lieu de stockage.
 */
@Entity
@Table(name = "pdv_lot_stock")
@Getter
@Setter
@NoArgsConstructor
public class LotStock extends BaseEntity {

    public enum Origine {
        /** Stock deja en magasin au passage au cout par lot. */
        STOCK_EXISTANT,
        /** Reception, entree manuelle ou stock initial d'un article. */
        ENTREE,
        /** Surplus constate a l'inventaire. */
        INVENTAIRE,
        /** Retour qu'aucune sortie connue ne permet de remettre dans son lot. */
        RETOUR
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @Column(name = "date_entree", nullable = false)
    private Instant dateEntree;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Origine origine;

    @Column(length = 255)
    private String reference;

    /** Nul si l'article n'avait aucun cout connu : compte pour zero dans la marge. */
    @Column(name = "cout_unitaire", precision = 18, scale = 4)
    private BigDecimal coutUnitaire;

    @Column(name = "quantite_initiale", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantiteInitiale;

    @Column(name = "quantite_restante", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantiteRestante;
}
