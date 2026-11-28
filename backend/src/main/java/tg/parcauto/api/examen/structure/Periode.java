package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Trimestre ou semestre d'une annee scolaire. */
@Entity
@Table(name = "exa_periode")
@Getter
@Setter
@NoArgsConstructor
public class Periode extends BaseEntity {

    @Column(name = "annee_id", nullable = false, updatable = false)
    private Long anneeId;

    @Column(nullable = false, length = 40)
    private String libelle;

    @Column(nullable = false)
    private int ordre;

    @Column(nullable = false)
    private LocalDate debut;

    @Column(nullable = false)
    private LocalDate fin;
}
