package tg.parcauto.api.comptabilite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Compte de charge choisi pour une categorie de depense. */
@Entity
@Table(name = "cpt_affectation")
@Getter
@Setter
@NoArgsConstructor
public class AffectationCompte extends BaseEntity {

    @Column(nullable = false, length = 40)
    private String cle;

    @Column(nullable = false, length = 12)
    private String compte;
}
