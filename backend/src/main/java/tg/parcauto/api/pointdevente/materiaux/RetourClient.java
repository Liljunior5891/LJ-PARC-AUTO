package tg.parcauto.api.pointdevente.materiaux;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.pointdevente.lieu.LieuStock;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Retour de marchandise deja livree (Commerce general), en vue d'un echange.
 * <p>
 * Le caissier le saisit depuis la vente d'origine ; le gerant (ou l'administrateur)
 * le valide. A la validation, la vente est corrigee comme pour un solde du reste,
 * la marchandise en bon etat revient en stock (celle abimee sort en perte), la
 * valeur diminue d'abord ce que le client doit encore sur cette vente et le reste
 * devient un avoir sur son compte : il paie l'echange a la caisse (« Compte client »),
 * et ce qui n'est pas utilise peut lui etre rembourse depuis son compte.
 */
@Entity
@Table(name = "pdv_retour_client")
@Getter
@Setter
@NoArgsConstructor
public class RetourClient extends BaseEntity {

    public enum Statut { EN_ATTENTE, VALIDE, REFUSE, ANNULE }

    @Column(nullable = false, length = 40)
    private String numero;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vente_id", nullable = false)
    private Vente vente;

    /** Client dont le compte recoit l'avoir. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientPdv client;

    /** Lieu ou la marchandise revient (entrepots) ; nul : celui de chaque ligne vendue. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lieu_id")
    private LieuStock lieu;

    @Column(name = "date_retour", nullable = false)
    private Instant dateRetour;

    @Column(name = "auteur_id", nullable = false)
    private Long auteurId;

    @Column(name = "auteur_nom", nullable = false, length = 150)
    private String auteurNom;

    @Column(nullable = false, length = 255)
    private String motif;

    /** Valeur des lignes rendues, avant la remise globale de la vente. */
    @Column(name = "montant_brut", nullable = false, precision = 16, scale = 2)
    private BigDecimal montantBrut;

    /** Valeur nette rendue (prix reellement payes). */
    @Column(nullable = false, precision = 16, scale = 2)
    private BigDecimal montant;

    /** Part qui a diminue ce que le client devait sur la vente (a la validation). */
    @Column(name = "montant_deduit", nullable = false, precision = 16, scale = 2)
    private BigDecimal montantDeduit = BigDecimal.ZERO;

    /** Part versee en avoir sur le compte du client (a la validation). */
    @Column(name = "montant_avoir", nullable = false, precision = 16, scale = 2)
    private BigDecimal montantAvoir = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.EN_ATTENTE;

    @Column(name = "traite_par", length = 150)
    private String traitePar;

    @Column(name = "traite_le")
    private Instant traiteLe;

    @Column(name = "motif_refus", length = 255)
    private String motifRefus;

    @OneToMany(mappedBy = "retour", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<LigneRetourClient> lignes = new ArrayList<>();

    public void ajouter(LigneRetourClient ligne) {
        ligne.setRetour(this);
        lignes.add(ligne);
    }
}
