package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Note d'un eleve a une evaluation ; vide si pas encore saisie, absent sinon. */
@Entity
@Table(name = "ecl_note")
@Getter
@Setter
@NoArgsConstructor
public class NoteEvaluation extends BaseEntity {

    @Column(name = "evaluation_id")
    private Long evaluationId;

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column
    private BigDecimal note;

    @Column(nullable = false)
    private boolean absent;
}
