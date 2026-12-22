package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Devoir, interrogation ou composition d'une matiere dans une classe, sur une periode. */
@Entity
@Table(name = "ecl_evaluation")
@Getter
@Setter
@NoArgsConstructor
public class Evaluation extends BaseEntity {

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "matiere_id")
    private Long matiereId;

    @Column(name = "periode_id")
    private Long periodeId;

    @Column
    private String type;

    @Column
    private String libelle;

    @Column(name = "date_evaluation")
    private LocalDate dateEvaluation;

    @Column
    private BigDecimal bareme = BigDecimal.valueOf(20);

    @Column
    private BigDecimal poids = BigDecimal.ONE;

    @Column(name = "auteur_id")
    private Long auteurId;

    @Column
    private String auteur;
}
