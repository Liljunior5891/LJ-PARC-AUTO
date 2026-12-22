package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Type de chambre et ses prix. */
@Entity
@Table(name = "htl_type_chambre")
@Getter
@Setter
@NoArgsConstructor
public class TypeChambre extends BaseEntity {

    @Column(name = "nom")
    private String nom;

    @Column(name = "description")
    private String description;

    @Column(name = "capacite", nullable = false)
    private int capacite = 2;

    @Column(name = "prix_nuit")
    private BigDecimal prixNuit;

    @Column(name = "prix_weekend")
    private BigDecimal prixWeekend;

    @Column(name = "actif", nullable = false)
    private boolean actif = true;
}
