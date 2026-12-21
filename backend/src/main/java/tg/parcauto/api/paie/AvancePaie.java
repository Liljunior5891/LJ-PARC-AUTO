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
import java.time.LocalDate;

/** Avance sur salaire, retenue sur le bulletin de {@code moisRetenue} (AAAA-MM). */
@Entity
@Table(name = "paie_avance")
@Getter
@Setter
@NoArgsConstructor
public class AvancePaie extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employe_id")
    private EmployePaie employe;

    @Column(name = "date_avance", nullable = false)
    private LocalDate dateAvance;

    @Column(nullable = false)
    private BigDecimal montant;

    @Column(name = "mois_retenue", nullable = false, length = 7)
    private String moisRetenue;

    private String motif;
}
