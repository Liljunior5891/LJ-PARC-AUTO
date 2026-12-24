package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalTime;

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

    /** Heure attendue quand la classe n'a pas d'emploi du temps. */
    @Column(name = "heure_entree", nullable = false)
    private LocalTime heureEntree = LocalTime.of(7, 30);

    @Column(name = "tolerance_minutes", nullable = false)
    private int toleranceMinutes = 5;

    /** Message au parent a chaque arrivee et sortie. */
    @Column(name = "notifier_pointages", nullable = false)
    private boolean notifierPointages;

    @Column(name = "paiement_en_ligne", nullable = false)
    private boolean paiementEnLigne;

    @Column(name = "preinscription_en_ligne", nullable = false)
    private boolean preinscriptionEnLigne;

    /** Au bas des certificats. */
    @Column
    private String signataire;

    @Column
    private String ville;
}
