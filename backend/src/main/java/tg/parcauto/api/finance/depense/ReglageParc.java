package tg.parcauto.api.finance.depense;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Reglages de la gestion de parc, modifies par l'administrateur. Sans ligne, tout est desactive. */
@Entity
@Table(name = "parc_reglage")
@Getter
@Setter
@NoArgsConstructor
public class ReglageParc extends BaseEntity {

    /** Une depense saisie par le gestionnaire attend l'administrateur avant de compter. */
    @Column(name = "validation_depenses", nullable = false)
    private boolean validationDepenses;

    /** Heure de debut du service (0-23) : en mouvement avant, alerte « hors horaires ». */
    @Column(name = "gps_heure_debut_service", nullable = false)
    private int gpsHeureDebutService = 5;

    /** Heure de fin du service (0-23), exclue. Egale au debut : alerte desactivee. */
    @Column(name = "gps_heure_fin_service", nullable = false)
    private int gpsHeureFinService = 21;
}
