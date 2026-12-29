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

/** Reservation d'une chambre, puis sejour une fois le client arrive. */
@Entity
@Table(name = "htl_reservation")
@Getter
@Setter
@NoArgsConstructor
public class ReservationHotel extends BaseEntity {

    @Column(name = "numero")
    private String numero;

    @Column(name = "chambre_id")
    private Long chambreId;

    @Column(name = "arrivee")
    private LocalDate arrivee;

    @Column(name = "depart")
    private LocalDate depart;

    @Column(name = "adultes", nullable = false)
    private int adultes = 1;

    @Column(name = "enfants", nullable = false)
    private int enfants;

    @Column(name = "client_nom")
    private String clientNom;

    @Column(name = "telephone")
    private String telephone;

    @Column(name = "email")
    private String email;

    @Column(name = "nationalite")
    private String nationalite;

    @Column(name = "piece_type")
    private String pieceType;

    @Column(name = "piece_numero")
    private String pieceNumero;

    @Column(name = "statut")
    private String statut = "CONFIRMEE";

    @Column(name = "origine")
    private String origine = "RECEPTION";

    @Column(name = "montant_nuits")
    private BigDecimal montantNuits = BigDecimal.ZERO;

    @Column(name = "montant_taxe")
    private BigDecimal montantTaxe = BigDecimal.ZERO;

    @Column(name = "remise")
    private BigDecimal remise = BigDecimal.ZERO;

    @Column(name = "montant_extras")
    private BigDecimal montantExtras = BigDecimal.ZERO;

    @Column(name = "note")
    private String note;

    @Column(name = "arrive_le")
    private Instant arriveLe;

    @Column(name = "parti_le")
    private Instant partiLe;

    @Column(name = "facture_numero")
    private String factureNumero;

    @Column(name = "motif_annulation")
    private String motifAnnulation;

    @Column(name = "jeton_empreinte")
    private String jetonEmpreinte;

    @Column(name = "paygate_identifiant")
    private String paygateIdentifiant;

    @Column(name = "reseau")
    private String reseau;

    @Column(name = "telephone_paiement")
    private String telephonePaiement;

    @Column(name = "acompte_demande")
    private BigDecimal acompteDemande;

    /** Acompte recu par PayGate : il est chez Nova, qui le reverse a l'hotel. */
    @Column(name = "acompte_paye_le")
    private Instant acomptePayeLe;

    /** Acompte recu apres l'annulation, chambre reprise entre-temps : Nova le rend au client. */
    @Column(name = "a_rembourser", nullable = false)
    private boolean aRembourser;
}
