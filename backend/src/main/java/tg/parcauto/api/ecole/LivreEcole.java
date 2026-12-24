package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Livre de la bibliotheque, avec son nombre d'exemplaires. */
@Entity
@Table(name = "ecl_livre")
@Getter
@Setter
@NoArgsConstructor
public class LivreEcole extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column
    private String titre;

    @Column
    private String auteur;

    @Column
    private String reference;

    @Column
    private String rayon;

    @Column
    private int exemplaires;

    @Column
    private boolean actif;
}
