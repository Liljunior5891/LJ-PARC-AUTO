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

    /** Retenue de cette avance sur le bulletin de son mois. */
    LigneBulletin ligne() {
        return LigneBulletin.de(LigneBulletin.Nature.RETENUE, LigneBulletin.Origine.AVANCE, libelleRetenue(), montant, false, false);
    }

    boolean retenuePar(LigneBulletin l) {
        return l.getOrigine() == LigneBulletin.Origine.AVANCE && libelleRetenue().equals(l.getLibelle());
    }

    private String libelleRetenue() {
        return "Avance du " + dateAvance.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }
}
