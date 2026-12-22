package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Prix de la nuit entre deux dates, pour un type de chambre ou pour tous. */
@Entity
@Table(name = "htl_saison")
@Getter
@Setter
@NoArgsConstructor
public class Saison extends BaseEntity {

    @Column(name = "nom")
    private String nom;

    @Column(name = "debut")
    private LocalDate debut;

    @Column(name = "fin")
    private LocalDate fin;

    @Column(name = "type_id")
    private Long typeId;

    @Column(name = "prix_nuit")
    private BigDecimal prixNuit;
}
