package tg.parcauto.api.paie;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Bulletin de paie d'un employe pour un mois. Il garde une copie de la fiche :
 * modifier la fiche ensuite ne change pas un bulletin deja etabli. Brouillon,
 * il se modifie ; valide, l'employe le voit ; paye, il ne bouge plus.
 */
@Entity
@Table(name = "paie_bulletin")
@Getter
@Setter
@NoArgsConstructor
public class BulletinPaie extends BaseEntity {

    public enum Statut { BROUILLON, VALIDE, PAYE }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employe_id")
    private EmployePaie employe;

    @Column(nullable = false, length = 7)
    private String mois;

    @Column(nullable = false, length = 170)
    private String nom;

    @Column(nullable = false, length = 20)
    private String matricule;

    @Column(length = 80)
    private String fonction;

    @Column(name = "numero_cnss", length = 30)
    private String numeroCnss;

    @Column(name = "salaire_base", nullable = false)
    private BigDecimal salaireBase = BigDecimal.ZERO;

    @Column(name = "personnes_a_charge", nullable = false)
    private int personnesACharge;

    @Column(name = "jours_absence", nullable = false)
    private int joursAbsence;

    @Column(name = "minutes_retard", nullable = false)
    private int minutesRetard;

    @Column(nullable = false)
    private BigDecimal brut = BigDecimal.ZERO;

    @Column(name = "cotisations_salariales", nullable = false)
    private BigDecimal cotisationsSalariales = BigDecimal.ZERO;

    @Column(name = "cotisations_patronales", nullable = false)
    private BigDecimal cotisationsPatronales = BigDecimal.ZERO;

    @Column(name = "base_imposable", nullable = false)
    private BigDecimal baseImposable = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal irpp = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal retenues = BigDecimal.ZERO;

    @Column(name = "net_a_payer", nullable = false)
    private BigDecimal netAPayer = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Statut statut = Statut.BROUILLON;

    @Column(name = "valide_le")
    private Instant valideLe;

    @Column(name = "valide_par", length = 100)
    private String validePar;

    @Column(name = "paye_le")
    private LocalDate payeLe;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode_paiement", length = 20)
    private EmployePaie.ModePaiement modePaiement;

    @Column(name = "reference_paiement", length = 60)
    private String referencePaiement;

    @OneToMany(mappedBy = "bulletin", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ordre, id")
    private List<LigneBulletin> lignes = new ArrayList<>();
}
