package tg.parcauto.api.pointdevente.materiaux;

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
import tg.parcauto.api.pointdevente.vente.LigneVente;

import java.math.BigDecimal;

/** Ligne d'un retour : quantite rendue d'une ligne de la vente, et son etat. */
@Entity
@Table(name = "pdv_ligne_retour_client")
@Getter
@Setter
@NoArgsConstructor
public class LigneRetourClient extends BaseEntity {

    /** BON : revient en stock ; ABIME : sort en perte. */
    public enum Etat { BON, ABIME }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "retour_id", nullable = false)
    private RetourClient retour;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ligne_vente_id", nullable = false)
    private LigneVente ligneVente;

    /** Quantite rendue, dans l'unite de vente de la ligne. */
    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    /** Quantite rendue en unite de base (fixee a la validation). */
    @Column(name = "quantite_base", precision = 14, scale = 3)
    private BigDecimal quantiteBase;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Etat etat = Etat.BON;

    /** Marchandise vendue mais pas encore remise au client : elle n'a pas quitte le magasin. */
    @Column(name = "non_livre", nullable = false)
    private boolean nonLivre;

    /** Part de la remise de la ligne qui suit la quantite rendue. */
    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal remise;

    /** Valeur de la quantite rendue, remise de ligne deduite. */
    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal total;
}
