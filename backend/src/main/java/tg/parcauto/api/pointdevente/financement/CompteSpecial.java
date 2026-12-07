package tg.parcauto.api.pointdevente.financement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/**
 * Compte special d'un groupe de produits finances par des associes. Virtuel :
 * l'argent reste dans la tresorerie de l'entreprise, le compte en suit
 * l'affectation (apports, cout des ventes encaissees, achats).
 */
@Entity
@Table(name = "pdv_compte_special")
@Getter
@Setter
@NoArgsConstructor
public class CompteSpecial extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String nom;

    @Column(length = 500)
    private String note;

    @Column(name = "ouvert_le", nullable = false)
    private Instant ouvertLe;

    @Column(nullable = false)
    private boolean actif = true;
}
