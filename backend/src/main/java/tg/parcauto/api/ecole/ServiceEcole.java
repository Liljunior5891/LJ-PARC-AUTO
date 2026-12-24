package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Service payant de l'ecole : cantine, ligne de transport ou autre. */
@Entity
@Table(name = "ecl_service")
@Getter
@Setter
@NoArgsConstructor
public class ServiceEcole extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column
    private String type;

    @Column
    private String nom;

    @Column
    private String details;

    @Column
    private BigDecimal montant;

    @Column
    private boolean mensuel;

    @Column
    private Integer capacite;

    @Column
    private boolean actif;
}
