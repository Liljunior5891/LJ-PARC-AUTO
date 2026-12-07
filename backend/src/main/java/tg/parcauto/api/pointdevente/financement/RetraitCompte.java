package tg.parcauto.api.pointdevente.financement;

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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Retrait d'un financeur sur un compte special, ou son depart. Demande par
 * l'administrateur ou le gerant, valide par l'administrateur qui dit d'ou sort
 * l'argent. Valide, il diminue le solde du compte et la tresorerie.
 */
@Entity
@Table(name = "pdv_compte_special_retrait")
@Getter
@Setter
@NoArgsConstructor
public class RetraitCompte extends BaseEntity {

    public enum Type {
        RETRAIT("Retrait"), DEPART("Depart");

        private final String libelle;

        Type(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Statut { DEMANDE, VALIDE, REFUSE, ANNULE }

    public enum Source { BANQUE, COFFRE }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte_id", nullable = false)
    private CompteSpecial compte;

    @Column(nullable = false, length = 40)
    private String numero;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(name = "associe_id", nullable = false)
    private Long associeId;

    @Column(name = "associe_nom", nullable = false, length = 150)
    private String associeNom;

    @Column(name = "montant_demande", precision = 16, scale = 2)
    private BigDecimal montantDemande;

    /** Verse au financeur : {@code montantCompte + montantRachat}. */
    @Column(precision = 16, scale = 2)
    private BigDecimal montant;

    /** Pris sur le solde du compte. */
    @Column(name = "montant_compte", precision = 16, scale = 2)
    private BigDecimal montantCompte;

    /** Part du stock rachetee au cout par l'entreprise (depart). */
    @Column(name = "montant_rachat", precision = 16, scale = 2)
    private BigDecimal montantRachat;

    /** Taux de financement du partant, repris par l'entreprise. */
    @Column(name = "taux_financement", precision = 5, scale = 2)
    private BigDecimal tauxFinancement;

    @Column(length = 500)
    private String motif;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.DEMANDE;

    @Column(name = "demande_par_nom", nullable = false, length = 150)
    private String demandeParNom;

    @Column(name = "demande_le", nullable = false)
    private Instant demandeLe;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Source source;

    @Column(name = "coffre_id")
    private Long coffreId;

    @Column(length = 100)
    private String banque;

    @Column(length = 80)
    private String reference;

    @Column(name = "date_versement")
    private LocalDate dateVersement;

    @Column(name = "traite_par_nom", length = 150)
    private String traiteParNom;

    @Column(name = "traite_le")
    private Instant traiteLe;

    @Column(name = "motif_refus", length = 500)
    private String motifRefus;

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par_nom", length = 150)
    private String annuleParNom;

    @Column(name = "motif_annulation", length = 500)
    private String motifAnnulation;

    /** Libelle dans la tresorerie (compte de l'entreprise, coffre, journal de banque). */
    /** Date du versement (midi, heure de Lome) : la meme dans la tresorerie et le journal de banque. */
    public java.time.Instant instantVersement() {
        return dateVersement.atTime(12, 0).atZone(java.time.ZoneId.of("Africa/Lome")).toInstant();
    }

    public String libelleTresorerie() {
        return (type == Type.DEPART ? "Depart de " : "Retrait de capital de ") + associeNom + " (compte "
                + compte.getNom() + ")" + (reference == null ? "" : " - ref. " + reference);
    }
}
