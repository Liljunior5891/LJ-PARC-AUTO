package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Encaissement de scolarite, avec son recu ; une annulation le garde en ANNULE. */
@Entity
@Table(name = "ecl_paiement")
@Getter
@Setter
@NoArgsConstructor
public class PaiementScolarite extends BaseEntity {

    @Column
    private String numero;

    @Column(name = "inscription_id")
    private Long inscriptionId;

    @Column
    private BigDecimal montant;

    @Column(name = "date_paiement")
    private LocalDate datePaiement;

    @Column
    private String mode;

    @Column
    private String reference;

    @Column
    private String payeur;

    @Column
    private String auteur;

    @Column
    private String statut = "VALIDE";

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par")
    private String annulePar;

    @Column(name = "motif_annulation")
    private String motifAnnulation;
}
