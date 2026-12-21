package tg.parcauto.api.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Prime ou indemnite versee chaque mois a un employe. */
@Entity
@Table(name = "paie_element_fixe")
@Getter
@Setter
@NoArgsConstructor
public class ElementFixe extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employe_id")
    private EmployePaie employe;

    @Column(nullable = false, length = 80)
    private String libelle;

    @Column(nullable = false)
    private BigDecimal montant;

    @Column(nullable = false)
    private boolean imposable = true;

    @Column(nullable = false)
    private boolean cotisable = true;
}
