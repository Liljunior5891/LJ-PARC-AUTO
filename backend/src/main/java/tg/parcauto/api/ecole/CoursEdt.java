package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalTime;

/** Cours de l'emploi du temps : une classe, une matiere, un prof, une salle, un jour et une plage horaire. */
@Entity
@Table(name = "ecl_cours")
@Getter
@Setter
@NoArgsConstructor
public class CoursEdt extends BaseEntity {

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "matiere_id")
    private Long matiereId;

    @Column(name = "prof_id")
    private Long profId;

    @Column(name = "salle_id")
    private Long salleId;

    @Column(nullable = false)
    private int jour;

    @Column(name = "heure_debut")
    private LocalTime heureDebut;

    @Column(name = "heure_fin")
    private LocalTime heureFin;
}
