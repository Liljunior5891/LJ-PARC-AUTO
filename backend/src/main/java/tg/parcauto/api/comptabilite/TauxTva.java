package tg.parcauto.api.comptabilite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Taux de TVA a partir d'une date (zero : non assujettie). Aucune ligne tant que le reglage n'a jamais change. */
@Entity
@Table(name = "cpt_taux_tva")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class TauxTva extends BaseEntity {

    @Column(nullable = false)
    private LocalDate depuis;

    @Column(nullable = false)
    private BigDecimal taux;
}
