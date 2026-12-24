package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Cahier de texte : lecon faite et devoirs donnes, visibles des parents. */
@Entity
@Table(name = "ecl_cahier")
@Getter
@Setter
@NoArgsConstructor
public class CahierTexte extends BaseEntity {

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "matiere_id")
    private Long matiereId;

    @Column(name = "date_cours")
    private LocalDate dateCours;

    @Column
    private String lecon;

    @Column
    private String devoirs;

    @Column(name = "devoirs_pour")
    private LocalDate devoirsPour;

    @Column
    private String auteur;
}
