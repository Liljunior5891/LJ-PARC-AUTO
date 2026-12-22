package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Sanction disciplinaire d'un eleve. */
@Entity
@Table(name = "ecl_sanction")
@Getter
@Setter
@NoArgsConstructor
public class Sanction extends BaseEntity {

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "date_sanction")
    private LocalDate dateSanction;

    @Column
    private String type;

    @Column
    private String motif;

    @Column(nullable = false)
    private int jours;

    @Column
    private String auteur;
}
