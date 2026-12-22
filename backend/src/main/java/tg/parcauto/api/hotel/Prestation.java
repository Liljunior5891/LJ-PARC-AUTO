package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Prestation proposee a la reception (minibar, blanchisserie, transfert...). */
@Entity
@Table(name = "htl_prestation")
@Getter
@Setter
@NoArgsConstructor
public class Prestation extends BaseEntity {

    @Column(name = "nom")
    private String nom;

    @Column(name = "prix")
    private BigDecimal prix;

    @Column(name = "actif", nullable = false)
    private boolean actif = true;
}
