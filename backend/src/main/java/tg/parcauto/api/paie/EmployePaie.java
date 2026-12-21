package tg.parcauto.api.paie;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Fiche de paie d'un employe : contrat, salaire, primes fixes, paiement. */
@Entity
@Table(name = "paie_employe")
@Getter
@Setter
@NoArgsConstructor
public class EmployePaie extends BaseEntity {

    public enum Contrat { CDI, CDD, STAGE, JOURNALIER, PRESTATAIRE }

    public enum ModePaiement { ESPECES, VIREMENT, MOBILE_MONEY, CHEQUE }

    @Column(nullable = false, length = 20, updatable = false)
    private String matricule;

    @Column(nullable = false, length = 80)
    private String nom;

    @Column(length = 80)
    private String prenom;

    @Column(length = 30)
    private String telephone;

    @Column(length = 150)
    private String email;

    @Column(length = 80)
    private String fonction;

    @Column(length = 80)
    private String service;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_contrat", nullable = false, length = 20)
    private Contrat typeContrat = Contrat.CDI;

    @Column(name = "date_embauche")
    private LocalDate dateEmbauche;

    @Column(name = "date_sortie")
    private LocalDate dateSortie;

    @Column(name = "numero_cnss", length = 30)
    private String numeroCnss;

    @Column(name = "salaire_base", nullable = false)
    private BigDecimal salaireBase = BigDecimal.ZERO;

    @Column(name = "personnes_a_charge", nullable = false)
    private int personnesACharge;

    @Column(name = "soumis_cotisations", nullable = false)
    private boolean soumisCotisations = true;

    @Column(name = "soumis_irpp", nullable = false)
    private boolean soumisIrpp = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode_paiement", nullable = false, length = 20)
    private ModePaiement modePaiement = ModePaiement.ESPECES;

    @Column(name = "coordonnees_paiement", length = 60)
    private String coordonneesPaiement;

    @Column(name = "employe_presence_id")
    private Long employePresenceId;

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    @Column(nullable = false)
    private boolean actif = true;

    @OneToMany(mappedBy = "employe", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ElementFixe> elements = new ArrayList<>();

    public String nomComplet() {
        return prenom == null || prenom.isBlank() ? nom : prenom + " " + nom;
    }
}
