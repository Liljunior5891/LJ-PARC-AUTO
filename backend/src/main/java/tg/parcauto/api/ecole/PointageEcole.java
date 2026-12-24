package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;
import java.time.LocalTime;

/** Passage d'un badge a l'entree ou a la sortie : eleve, compte, ou personnel sans compte. */
@Entity
@Table(name = "ecl_pointage")
@Getter
@Setter
@NoArgsConstructor
public class PointageEcole extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    @Column(name = "badge_id")
    private Long badgeId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column
    private LocalDate jour;

    @Column
    private LocalTime heure;

    @Column
    private String sens;

    @Column(name = "retard_minutes")
    private int retardMinutes;

    @Column(name = "saisi_par")
    private String saisiPar;
}
