package tg.parcauto.api.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Tranche du bareme annuel de l'IRPP : de son seuil jusqu'au seuil de la tranche suivante. */
@Entity
@Table(name = "paie_tranche_irpp")
@Getter
@Setter
@NoArgsConstructor
public class TrancheIrpp extends BaseEntity {

    @Column(nullable = false)
    private BigDecimal seuil;

    @Column(nullable = false)
    private BigDecimal taux;
}
