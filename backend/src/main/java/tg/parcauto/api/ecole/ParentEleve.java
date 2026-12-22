package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;


/** Compte parent : son telephone est celui de la fiche de ses enfants. */
@Entity
@Table(name = "ecl_parent")
@Getter
@Setter
@NoArgsConstructor
public class ParentEleve extends BaseEntity {

    @Column
    private String telephone;

    @Column
    private String nom;

    @Column(name = "mot_de_passe_hash")
    private String motDePasseHash;

    @Column(name = "mot_de_passe_a_changer", nullable = false)
    private boolean motDePasseAChanger = true;

    @Column(nullable = false)
    private boolean actif = true;
}
