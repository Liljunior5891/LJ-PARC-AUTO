package tg.parcauto.api.pointdevente.approvisionnement;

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
import java.math.RoundingMode;

/** Produit commande : quantite et cout prevus, puis quantite effectivement recue. */
@Entity
@Table(name = "pdv_ligne_commande_fournisseur")
@Getter
@Setter
@NoArgsConstructor
public class LigneCommandeFournisseur extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "commande_id", nullable = false)
    private CommandeFournisseur commande;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    @Column(name = "cout_unitaire", precision = 20, scale = 6)
    private BigDecimal coutUnitaire;

    @Column(name = "quantite_recue", precision = 14, scale = 3)
    private BigDecimal quantiteRecue;

    /** Total saisi pour toute la ligne : il fait foi, le cout unitaire en est deduit. Nul si c'est le cout qui est saisi. */
    @Column(name = "total_saisi", precision = 16, scale = 2)
    private BigDecimal totalSaisi;

    public BigDecimal total() {
        return valeur(quantite);
    }

    /** Valeur de cette quantite : sa part du total saisi, sinon quantite x cout. */
    public BigDecimal valeur(BigDecimal q) {
        if (totalSaisi != null) {
            return totalSaisi.multiply(q).divide(quantite, 2, RoundingMode.HALF_UP);
        }
        return coutUnitaire == null ? BigDecimal.ZERO : coutUnitaire.multiply(q);
    }
}
