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

import java.math.BigDecimal;

/**
 * Associe qui finance un compte special, avec son taux de financement : la part
 * du capital du compte qui lui revient. Le reste revient a l'entreprise. Ce taux
 * est distinct de sa part de marge, reglee dans les benefices des associes.
 */
@Entity
@Table(name = "pdv_compte_special_financeur")
@Getter
@Setter
@NoArgsConstructor
public class FinanceurCompte extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte_id", nullable = false)
    private CompteSpecial compte;

    /** Compte utilisateur au profil ASSOCIE. */
    @Column(name = "associe_id", nullable = false)
    private Long associeId;

    @Column(name = "taux_financement", nullable = false, precision = 5, scale = 2)
    private BigDecimal tauxFinancement;
}
