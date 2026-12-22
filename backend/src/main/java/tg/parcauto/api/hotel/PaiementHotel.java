package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Encaissement d'un sejour (acompte ou reglement) ; une annulation le garde en ANNULE. */
@Entity
@Table(name = "htl_paiement")
@Getter
@Setter
@NoArgsConstructor
public class PaiementHotel extends BaseEntity {

    @Column(name = "numero")
    private String numero;

    @Column(name = "reservation_id")
    private Long reservationId;

    @Column(name = "montant")
    private BigDecimal montant;

    @Column(name = "date_paiement")
    private LocalDate datePaiement;

    @Column(name = "mode")
    private String mode;

    @Column(name = "reference")
    private String reference;

    @Column(name = "auteur")
    private String auteur;

    @Column(name = "statut")
    private String statut = "VALIDE";

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par")
    private String annulePar;

    @Column(name = "motif_annulation")
    private String motifAnnulation;
}
