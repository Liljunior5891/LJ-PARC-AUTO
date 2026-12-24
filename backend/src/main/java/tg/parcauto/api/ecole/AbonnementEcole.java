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

/** Eleve abonne a un service : ses echeances s'ajoutent a sa scolarite. */
@Entity
@Table(name = "ecl_abonnement")
@Getter
@Setter
@NoArgsConstructor
public class AbonnementEcole extends BaseEntity {

    @Column(name = "service_id")
    private Long serviceId;

    @Column(name = "inscription_id")
    private Long inscriptionId;

    @Column
    private LocalDate debut;

    @Column
    private LocalDate fin;

    @Column
    private BigDecimal montant;

    @Column
    private boolean mensuel;

    @Column
    private String arret;
}
