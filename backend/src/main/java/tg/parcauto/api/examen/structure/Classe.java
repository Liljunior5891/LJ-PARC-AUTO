package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Classe ou promotion d'une annee scolaire. */
@Entity
@Table(name = "exa_classe")
@Getter
@Setter
@NoArgsConstructor
public class Classe extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(name = "annee_id", nullable = false)
    private Long anneeId;

    @Column(name = "filiere_id")
    private Long filiereId;

    @Column(nullable = false, length = 80)
    private String nom;

    @Column(length = 40)
    private String niveau;

    @Column(nullable = false)
    private boolean actif = true;
}
