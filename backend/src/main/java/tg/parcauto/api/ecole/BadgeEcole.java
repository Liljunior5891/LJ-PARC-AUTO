package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Photo du badge d'un eleve ou d'un compte ; ou personnel sans compte, avec son nom et sa fonction. */
@Entity
@Table(name = "ecl_badge")
@Getter
@Setter
@NoArgsConstructor
public class BadgeEcole extends BaseEntity {

    @Column(name = "eleve_id", updatable = false)
    private Long eleveId;

    @Column(name = "utilisateur_id", updatable = false)
    private Long utilisateurId;

    @Column(name = "etablissement_id", updatable = false)
    private Long etablissementId;

    @Column(length = 150)
    private String nom;

    @Column(length = 80)
    private String fonction;

    @Column(columnDefinition = "text")
    private String photo;

    @Column(nullable = false)
    private boolean actif = true;
}
