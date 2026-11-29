package tg.parcauto.api.examen.concours;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Inscription d'un candidat a un concours ouvert au public. Une fois reglee, le
 * candidat recoit une fiche eleve (sans classe) et compose depuis l'espace eleve.
 */
@Entity
@Table(name = "exa_inscription")
@Getter
@Setter
@NoArgsConstructor
public class Inscription extends BaseEntity {

    @Column(name = "examen_id", nullable = false, updatable = false)
    private Long examenId;

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(nullable = false, length = 80)
    private String nom;

    @Column(length = 80)
    private String prenom;

    @Column(name = "date_naissance")
    private LocalDate dateNaissance;

    @Column(nullable = false, length = 30)
    private String telephone;

    @Column(length = 150)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private StatutInscription statut = StatutInscription.EN_ATTENTE;

    @Column(nullable = false, precision = 12, scale = 0)
    private BigDecimal montant = BigDecimal.ZERO;

    @Column(length = 10)
    private String reseau;

    @Column(name = "telephone_paiement", length = 20)
    private String telephonePaiement;

    @Column(name = "paygate_identifiant", length = 40)
    private String paygateIdentifiant;

    @Column(name = "tx_reference", length = 60)
    private String txReference;

    @Column(name = "reference_paiement", length = 60)
    private String referencePaiement;

    @Column(name = "payee_le")
    private Instant payeeLe;

    @Column(name = "jeton_empreinte", nullable = false, length = 64)
    private String jetonEmpreinte;

    @Column(name = "identifiants_remis", nullable = false)
    private boolean identifiantsRemis;

    public String nomComplet() {
        return prenom == null || prenom.isBlank() ? nom : prenom + " " + nom;
    }
}
