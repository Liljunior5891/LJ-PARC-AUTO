package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Livre prete a un eleve ; perdu, il sort du fonds. */
@Entity
@Table(name = "ecl_emprunt")
@Getter
@Setter
@NoArgsConstructor
public class EmpruntLivre extends BaseEntity {

    @Column(name = "livre_id")
    private Long livreId;

    @Column(name = "eleve_id")
    private Long eleveId;

    @Column(name = "emprunte_le")
    private LocalDate emprunteLe;

    @Column(name = "retour_prevu")
    private LocalDate retourPrevu;

    @Column(name = "rendu_le")
    private LocalDate renduLe;

    @Column
    private boolean perdu;
}
