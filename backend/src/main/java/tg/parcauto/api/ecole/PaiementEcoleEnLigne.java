package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Paiement mobile money demande par un parent ; paye, il devient un encaissement de scolarite. */
@Entity
@Table(name = "ecl_paiement_en_ligne")
@Getter
@Setter
@NoArgsConstructor
public class PaiementEcoleEnLigne extends BaseEntity {

    @Column
    private String identifiant;

    @Column(name = "inscription_id")
    private Long inscriptionId;

    @Column(name = "parent_id")
    private Long parentId;

    @Column
    private String payeur;

    @Column
    private BigDecimal montant;

    @Column
    private String telephone;

    @Column
    private String reseau;

    @Column
    private String statut = "ATTENTE";

    @Column(name = "paiement_id")
    private Long paiementId;
}
