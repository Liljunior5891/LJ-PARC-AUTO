package tg.parcauto.api.examen.personne;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/**
 * Eleve d'un etablissement. Il n'a pas de compte utilisateur : il se connecte a
 * l'espace eleve avec le code de l'etablissement, son matricule et son mot de passe.
 */
@Entity
@Table(name = "exa_eleve")
@Getter
@Setter
@NoArgsConstructor
public class Eleve extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column(nullable = false, length = 30, updatable = false)
    private String matricule;

    @Column(nullable = false, length = 80)
    private String nom;

    @Column(length = 80)
    private String prenom;

    @Column(length = 1)
    private String sexe;

    @Column(name = "date_naissance")
    private LocalDate dateNaissance;

    @Column(length = 30)
    private String telephone;

    @Column(length = 150)
    private String email;

    @Column(name = "nom_parent", length = 120)
    private String nomParent;

    @Column(name = "telephone_parent", length = 30)
    private String telephoneParent;

    @Column(name = "mot_de_passe_hash", nullable = false, length = 100)
    private String motDePasseHash;

    /** Mot de passe donne par l'etablissement : l'eleve le change a sa premiere connexion. */
    @Column(name = "mot_de_passe_a_changer", nullable = false)
    private boolean motDePasseAChanger = true;

    /** Amenagement : temps supplementaire sur chaque examen (pourcentage regle par l'examen). */
    @Column(name = "tiers_temps", nullable = false)
    private boolean tiersTemps;

    /** Kit de salle : identifiant de l'eleve sur le serveur. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "origine_id")
    private Long origineId;

    @Column(nullable = false)
    private boolean actif = true;

    public String nomComplet() {
        return prenom == null || prenom.isBlank() ? nom : prenom + " " + nom;
    }
}
