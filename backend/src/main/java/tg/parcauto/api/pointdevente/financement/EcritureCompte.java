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

/**
 * Ecriture d'un compte special autre qu'un apport ou une vente : capital
 * d'ouverture, affectation de l'entreprise, stock repris ou rendu. Credit
 * positif, debit negatif.
 */
@Entity
@Table(name = "pdv_compte_special_ecriture")
@Getter
@Setter
@NoArgsConstructor
public class EcritureCompte extends BaseEntity {

    public enum Type {
        /** Capital deja engage par un financeur avant l'ouverture du compte. */
        OUVERTURE("Capital d'ouverture"),
        /** Argent de l'entreprise affecte au compte. */
        AFFECTATION("Affectation de l'entreprise"),
        /** Stock deja en magasin a l'entree d'un produit dans le compte, au cout d'achat. */
        STOCK_REPRIS("Stock repris"),
        /** Stock d'un produit qui sort du compte, rachete au cout par l'entreprise. */
        STOCK_RENDU("Stock rendu a l'entreprise");

        private final String libelle;

        Type(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Statut { VALIDE, ANNULE }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte_id", nullable = false)
    private CompteSpecial compte;

    @Column(nullable = false, length = 40)
    private String numero;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    /** Financeur concerne ; nul pour l'entreprise. */
    @Column(name = "associe_id")
    private Long associeId;

    @Column(name = "financeur_nom", length = 150)
    private String financeurNom;

    @Column(name = "perimetre_id")
    private Long perimetreId;

    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal montant;

    @Column(name = "date_ecriture", nullable = false)
    private Instant dateEcriture;

    @Column(nullable = false, length = 255)
    private String libelle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.VALIDE;

    @Column(name = "auteur_nom", nullable = false, length = 150)
    private String auteurNom;

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par_nom", length = 150)
    private String annuleParNom;

    @Column(name = "motif_annulation", length = 500)
    private String motifAnnulation;
}
