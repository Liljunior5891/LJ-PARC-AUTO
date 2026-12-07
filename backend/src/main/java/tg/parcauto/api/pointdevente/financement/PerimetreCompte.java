package tg.parcauto.api.pointdevente.financement;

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
import tg.parcauto.api.pointdevente.catalogue.Categorie;

import java.time.Instant;

/**
 * Produit ou categorie entiere rattache a un compte special, de {@code ajouteLe}
 * a {@code retireLe} (ouvert tant qu'il est nul). Une ligne n'est jamais
 * effacee : les ventes passees restent au compte qui finançait le produit.
 */
@Entity
@Table(name = "pdv_compte_special_perimetre")
@Getter
@Setter
@NoArgsConstructor
public class PerimetreCompte extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte_id", nullable = false)
    private CompteSpecial compte;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "article_id")
    private Article article;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categorie_id")
    private Categorie categorie;

    @Column(name = "ajoute_le", nullable = false)
    private Instant ajouteLe;

    @Column(name = "retire_le")
    private Instant retireLe;

    /** Vrai si la ligne couvrait l'instant donne. */
    public boolean couvre(Instant instant) {
        return !instant.isBefore(ajouteLe) && (retireLe == null || instant.isBefore(retireLe));
    }
}
