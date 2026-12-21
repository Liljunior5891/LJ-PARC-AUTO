package tg.parcauto.api.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Cotisation sociale (CNSS...) : part salariale, part patronale et plafond mensuel de la base. */
@Entity
@Table(name = "paie_cotisation")
@Getter
@Setter
@NoArgsConstructor
public class CotisationPaie extends BaseEntity {

    @Column(nullable = false, length = 80)
    private String libelle;

    @Column(name = "taux_salarie", nullable = false)
    private BigDecimal tauxSalarie = BigDecimal.ZERO;

    @Column(name = "taux_employeur", nullable = false)
    private BigDecimal tauxEmployeur = BigDecimal.ZERO;

    /** Nul = sans plafond. */
    private BigDecimal plafond;

    @Column(nullable = false)
    private int ordre;
}
