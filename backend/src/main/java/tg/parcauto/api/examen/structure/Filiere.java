package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Departement ou filiere : regroupe des classes. */
@Entity
@Table(name = "exa_filiere")
@Getter
@Setter
@NoArgsConstructor
public class Filiere extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(nullable = false, length = 100)
    private String nom;
}
