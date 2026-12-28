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

    /** Chiffres seuls, sans l'indicatif du Togo : « +228 90 00 00 00 » et « 90000000 » sont le meme numero. */
    public static String normaliser(String telephone) {
        if (telephone == null) {
            return null;
        }
        String c = telephone.replaceAll("\\D", "");
        if (c.startsWith("00")) {
            c = c.substring(2);
        }
        if (c.startsWith("228") && c.length() == 11) {
            c = c.substring(3);
        }
        return c.isEmpty() ? null : c;
    }
}
