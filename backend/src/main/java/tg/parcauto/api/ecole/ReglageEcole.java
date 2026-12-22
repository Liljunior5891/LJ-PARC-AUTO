package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Reglages du module Ecole : calcul des moyennes et messages aux parents. */
@Entity
@Table(name = "ecl_reglage")
@Getter
@Setter
@NoArgsConstructor
public class ReglageEcole extends BaseEntity {

    @Column(name = "poids_classe")
    private BigDecimal poidsClasse = BigDecimal.ONE;

    @Column(name = "poids_composition")
    private BigDecimal poidsComposition = BigDecimal.ONE;

    @Column(name = "seuil_passage")
    private BigDecimal seuilPassage = BigDecimal.TEN;

    @Column(name = "notifier_absences", nullable = false)
    private boolean notifierAbsences = true;

    @Column(name = "notifier_bulletins", nullable = false)
    private boolean notifierBulletins = true;

    @Column(name = "notifier_paiements", nullable = false)
    private boolean notifierPaiements = true;
}
