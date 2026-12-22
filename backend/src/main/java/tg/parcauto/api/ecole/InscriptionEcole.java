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

/** Inscription d'un eleve pour une annee scolaire, dans une classe. */
@Entity
@Table(name = "ecl_inscription")
@Getter
@Setter
@NoArgsConstructor
public class InscriptionEcole extends BaseEntity {

    @Column
    private String numero;

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "annee_id")
    private Long anneeId;

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "date_inscription")
    private LocalDate dateInscription;

    @Column(nullable = false)
    private boolean nouveau = true;

    @Column(nullable = false)
    private boolean redoublant;

    @Column
    private BigDecimal remise = BigDecimal.ZERO;

    @Column(name = "motif_remise")
    private String motifRemise;

    @Column
    private String statut = "ACTIVE";

    @Column
    private String decision;
}
