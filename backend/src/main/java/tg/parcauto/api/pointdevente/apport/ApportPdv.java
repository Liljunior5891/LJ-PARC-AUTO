package tg.parcauto.api.pointdevente.apport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Apport de fonds : argent qu'un associe ou un proche met dans l'entreprise.
 * Ni vente ni dette, il n'entre pas dans le benefice ; il augmente l'argent de
 * la banque, d'une caisse ouverte ou du coffre d'un gerant.
 */
@Entity
@Table(name = "pdv_apport")
@Getter
@Setter
@NoArgsConstructor
public class ApportPdv extends BaseEntity {

    public enum Mode {
        ESPECES("Especes"), VIREMENT("Virement"), MOBILE_MONEY("Mobile money"), CHEQUE("Cheque");

        private final String libelle;

        Mode(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Destination {
        BANQUE("Banque (compte de l'entreprise)"), CAISSE("Caisse"), COFFRE("Coffre du gerant");

        private final String libelle;

        Destination(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Statut { VALIDE, ANNULE }

    @Column(nullable = false, length = 40)
    private String numero;

    /** Compte au profil ASSOCIE qui apporte ; nul pour un nom libre. */
    @Column(name = "associe_id")
    private Long associeId;

    @Column(name = "apporteur_nom", nullable = false, length = 150)
    private String apporteurNom;

    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal montant;

    @Column(name = "date_apport", nullable = false)
    private LocalDate dateApport;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode_versement", nullable = false, length = 20)
    private Mode modeVersement;

    /** Bordereau, numero de virement ou de cheque, transaction mobile money. */
    @Column(length = 80)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Destination destination;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private SessionCaisse session;

    /** Entree d'especes passee sur la session ; retiree si l'apport est annule. */
    @Column(name = "mouvement_caisse_id")
    private Long mouvementCaisseId;

    /** Gerant dont le coffre recoit les especes. */
    @Column(name = "coffre_id")
    private Long coffreId;

    @Column(name = "coffre_nom", length = 150)
    private String coffreNom;

    @Column(length = 500)
    private String observations;

    @Column(name = "piece_chemin", length = 500)
    private String pieceChemin;

    @Column(name = "piece_nom", length = 255)
    private String pieceNom;

    @Column(name = "piece_type", length = 100)
    private String pieceType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.VALIDE;

    @Column(name = "auteur_nom", nullable = false, length = 150)
    private String auteurNom;

    @Column(name = "enregistre_le", nullable = false)
    private Instant enregistreLe;

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par_nom", length = 150)
    private String annuleParNom;

    @Column(name = "motif_annulation", length = 500)
    private String motifAnnulation;

    /** Compte special des produits finances auquel l'apport est destine ; nul sinon. */
    @Column(name = "compte_special_id")
    private Long compteSpecialId;

    /** Libelle des journaux : qui apporte, et comment. */
    public String libelle() {
        return "Apport de " + apporteurNom + " (" + modeVersement.getLibelle().toLowerCase()
                + (reference == null ? "" : " " + reference) + ")";
    }
}
