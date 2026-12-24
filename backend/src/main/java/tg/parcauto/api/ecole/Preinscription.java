package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Demande d'inscription envoyee par un parent depuis la page publique de l'etablissement. */
@Entity
@Table(name = "ecl_preinscription")
@Getter
@Setter
@NoArgsConstructor
public class Preinscription extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column
    private String numero;

    @Column
    private String nom;

    @Column
    private String prenom;

    @Column
    private String sexe;

    @Column(name = "date_naissance")
    private LocalDate dateNaissance;

    @Column(name = "nom_parent")
    private String nomParent;

    @Column(name = "telephone_parent")
    private String telephoneParent;

    @Column(name = "ecole_origine")
    private String ecoleOrigine;

    @Column
    private String message;

    @Column
    private String statut = "ATTENTE";

    @Column(name = "motif_refus")
    private String motifRefus;

    @Column(name = "inscription_id")
    private Long inscriptionId;

    @Column(name = "traite_par")
    private String traitePar;
}
