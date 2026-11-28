package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Matiere enseignee dans un etablissement, avec son coefficient par defaut. */
@Entity
@Table(name = "exa_matiere")
@Getter
@Setter
@NoArgsConstructor
public class Matiere extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(nullable = false, length = 100)
    private String nom;

    @Column(length = 20)
    private String code;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal coefficient = BigDecimal.ONE;

    @Column(nullable = false)
    private boolean actif = true;
}
