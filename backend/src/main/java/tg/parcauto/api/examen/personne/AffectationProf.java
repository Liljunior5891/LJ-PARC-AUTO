package tg.parcauto.api.examen.personne;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Le prof enseigne telle matiere dans telle classe. */
@Entity
@Table(name = "exa_affectation")
@Getter
@Setter
@NoArgsConstructor
public class AffectationProf extends BaseEntity {

    @Column(name = "prof_id", nullable = false, updatable = false)
    private Long profId;

    @Column(name = "classe_id", nullable = false, updatable = false)
    private Long classeId;

    @Column(name = "matiere_id", nullable = false, updatable = false)
    private Long matiereId;
}
