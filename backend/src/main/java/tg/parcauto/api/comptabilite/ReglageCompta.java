package tg.parcauto.api.comptabilite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Reglages comptables : date de debut des ecritures automatiques et TVA. */
@Entity
@Table(name = "cpt_reglage")
@Getter
@Setter
@NoArgsConstructor
public class ReglageCompta extends BaseEntity {

    @Column(name = "date_debut", nullable = false)
    private LocalDate dateDebut;

    @Column(name = "assujetti_tva", nullable = false)
    private boolean assujettiTva = true;

    @Column(name = "taux_tva", nullable = false)
    private BigDecimal tauxTva = BigDecimal.valueOf(18);

    BigDecimal tauxApplique() {
        return assujettiTva ? tauxTva : BigDecimal.ZERO;
    }
}
