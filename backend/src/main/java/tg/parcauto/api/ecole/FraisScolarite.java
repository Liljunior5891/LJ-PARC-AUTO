package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Frais d'une annee scolaire : pour toutes les classes ou une seule, avec son echeance. */
@Entity
@Table(name = "ecl_frais")
@Getter
@Setter
@NoArgsConstructor
public class FraisScolarite extends BaseEntity {

    @Column(name = "etablissement_id")
    private Long etablissementId;

    @Column(name = "annee_id")
    private Long anneeId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column
    private String libelle;

    @Column
    private BigDecimal montant;

    @Column
    private LocalDate echeance;

    @Column(name = "nouveaux_seulement", nullable = false)
    private boolean nouveauxSeulement;

    @Column(nullable = false)
    private int ordre;

    @Column(nullable = false)
    private boolean actif = true;
}
