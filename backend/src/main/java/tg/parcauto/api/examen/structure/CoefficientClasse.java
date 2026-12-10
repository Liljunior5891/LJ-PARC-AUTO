package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Coefficient d'une matiere propre a une classe ; a defaut, celui de la matiere s'applique. */
@Entity
@Table(name = "exa_coefficient_classe")
@Getter
@Setter
@NoArgsConstructor
public class CoefficientClasse extends BaseEntity {

    @Column(name = "classe_id", nullable = false, updatable = false)
    private Long classeId;

    @Column(name = "matiere_id", nullable = false, updatable = false)
    private Long matiereId;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal coefficient;
}
