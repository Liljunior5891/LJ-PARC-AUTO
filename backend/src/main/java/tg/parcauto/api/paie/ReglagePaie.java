package tg.parcauto.api.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Reglages de paie de l'entreprise : prix d'une journee, abattement, charges de famille, lien avec la presence. */
@Entity
@Table(name = "paie_reglage")
@Getter
@Setter
@NoArgsConstructor
public class ReglagePaie extends BaseEntity {

    @Column(name = "jours_par_mois", nullable = false)
    private int joursParMois = 26;

    @Column(name = "heures_par_jour", nullable = false)
    private BigDecimal heuresParJour = BigDecimal.valueOf(8);

    @Column(name = "abattement_taux", nullable = false)
    private BigDecimal abattementTaux = BigDecimal.valueOf(28);

    /** Plafond mensuel de l'abattement ; nul = sans plafond. */
    @Column(name = "abattement_plafond")
    private BigDecimal abattementPlafond;

    @Column(name = "deduction_par_charge", nullable = false)
    private BigDecimal deductionParCharge = BigDecimal.valueOf(10000);

    @Column(name = "charges_max", nullable = false)
    private int chargesMax = 6;

    @Column(name = "retenue_presence", nullable = false)
    private boolean retenuePresence = true;
}
