package tg.parcauto.api.comptabilite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Compte du plan de l'entreprise. */
@Entity
@Table(name = "cpt_compte")
@Getter
@Setter
@NoArgsConstructor
public class CompteComptable extends BaseEntity {

    @Column(nullable = false, length = 12, updatable = false)
    private String numero;

    @Column(nullable = false, length = 150)
    private String libelle;

    @Column(nullable = false)
    private boolean actif = true;
}
