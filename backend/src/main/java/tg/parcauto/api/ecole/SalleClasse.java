package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;


/** Salle de cours d'un etablissement, pour l'emploi du temps. */
@Entity
@Table(name = "ecl_salle")
@Getter
@Setter
@NoArgsConstructor
public class SalleClasse extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column
    private String nom;

    @Column
    private Integer capacite;

    @Column(nullable = false)
    private boolean actif = true;
}
