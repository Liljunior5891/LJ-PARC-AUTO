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

/** Absence ou retard d'un eleve, eventuellement sur un cours. */
@Entity
@Table(name = "ecl_absence")
@Getter
@Setter
@NoArgsConstructor
public class AbsenceEleve extends BaseEntity {

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "date_absence")
    private LocalDate dateAbsence;

    @Column(name = "heure_debut")
    private LocalTime heureDebut;

    @Column(name = "heure_fin")
    private LocalTime heureFin;

    @Column(name = "matiere_id")
    private Long matiereId;

    @Column
    private String type;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false)
    private boolean justifiee;

    @Column
    private String motif;

    @Column(name = "saisi_par")
    private String saisiPar;
}
