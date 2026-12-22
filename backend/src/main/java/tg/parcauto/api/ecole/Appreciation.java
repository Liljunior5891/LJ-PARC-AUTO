package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;


/** Appreciation d'un prof (matiere) ou du conseil de classe (matiere nulle) sur une periode. */
@Entity
@Table(name = "ecl_appreciation")
@Getter
@Setter
@NoArgsConstructor
public class Appreciation extends BaseEntity {

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "periode_id")
    private Long periodeId;

    @Column(name = "matiere_id")
    private Long matiereId;

    @Column
    private String texte;
}
