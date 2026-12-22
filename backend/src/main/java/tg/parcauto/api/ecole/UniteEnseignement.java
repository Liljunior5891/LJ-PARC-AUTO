package tg.parcauto.api.ecole;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

/** Universite : unite d'enseignement d'un niveau pour un semestre, avec ses credits et ses matieres. */
@Entity
@Table(name = "ecl_ue")
@Getter
@Setter
@NoArgsConstructor
public class UniteEnseignement extends BaseEntity {

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "periode_ordre", nullable = false)
    private int periodeOrdre;

    @Column
    private String code;

    @Column
    private String nom;

    @Column
    private BigDecimal credits;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "ecl_ue_matiere", joinColumns = @JoinColumn(name = "ue_id"))
    @Column(name = "matiere_id")
    private Set<Long> matiereIds = new LinkedHashSet<>();
}
