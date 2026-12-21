package tg.parcauto.api.comptabilite;

import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Ligne d'ecriture : un compte, au debit ou au credit. */
@Entity
@Table(name = "cpt_ligne")
@Getter
@Setter
@NoArgsConstructor
public class LigneEcriture extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ecriture_id")
    private EcritureComptable ecriture;

    @Column(nullable = false, length = 12)
    private String compte;

    @Column(length = 200)
    private String libelle;

    @Column(nullable = false)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal credit = BigDecimal.ZERO;

    @Column(name = "rapproche_le")
    private LocalDate rapprocheLe;
}
