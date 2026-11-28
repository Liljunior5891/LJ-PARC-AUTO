package tg.parcauto.api.examen.personne;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Fiche du prof, reliee a son compte utilisateur (profil PROF) : son domaine ; ses cours sont ses affectations. */
@Entity
@Table(name = "exa_prof")
@Getter
@Setter
@NoArgsConstructor
public class Prof extends BaseEntity {

    @Column(name = "utilisateur_id", nullable = false, updatable = false)
    private Long utilisateurId;

    @Column(length = 120)
    private String domaine;

    @Column(nullable = false)
    private boolean actif = true;
}
