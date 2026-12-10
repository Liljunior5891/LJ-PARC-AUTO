package tg.parcauto.api.agence.fonds;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Apport de fonds a une agence. Un apporteur fait entrer de l'argent neuf au
 * compte choisi ; le benefice reinvesti deplace de l'argent deja gagne (en
 * general le compte des commissions) vers le compte choisi. Ni l'un ni l'autre
 * n'est un revenu.
 */
@Entity
@Table(name = "agc_apport")
@Getter
@Setter
@NoArgsConstructor
public class ApportAgence extends BaseEntity {

    public enum Source {
        APPORTEUR("Apport"), BENEFICE("Bénéfice réinvesti");

        private final String libelle;

        Source(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Statut { VALIDE, ANNULE }

    @Column(name = "agence_id", nullable = false, updatable = false)
    private Long agenceId;

    @Column(nullable = false, length = 40, updatable = false)
    private String numero;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private Source source;

    @Column(name = "apporteur_id", updatable = false)
    private Long apporteurId;

    @Column(nullable = false, updatable = false)
    private long montant;

    @Column(name = "date_apport", nullable = false, updatable = false)
    private LocalDate dateApport;

    @Column(nullable = false, updatable = false)
    private LocalDate journee;

    @Column(name = "compte_id", nullable = false, updatable = false)
    private Long compteId;

    @Column(name = "compte_source_id", updatable = false)
    private Long compteSourceId;

    @Column(length = 500)
    private String observations;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.VALIDE;

    @Column(name = "auteur_nom", length = 150, updatable = false)
    private String auteurNom;

    @Column(name = "ecriture_id")
    private Long ecritureId;

    @Column(name = "annulation_ecriture_id")
    private Long annulationEcritureId;

    @Column(name = "annule_le")
    private Instant annuleLe;

    @Column(name = "annule_par_nom", length = 150)
    private String annuleParNom;

    @Column(name = "motif_annulation", length = 500)
    private String motifAnnulation;
}
