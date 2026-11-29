package tg.parcauto.api.examen.passation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/** Photo prise par la camera de l'eleve pendant l'examen, quand l'examen la demande. */
@Entity
@Table(name = "exa_photo")
@Getter
@Setter
@NoArgsConstructor
public class PhotoCopie extends BaseEntity {

    @Column(name = "copie_id", nullable = false, updatable = false)
    private Long copieId;

    @Column(name = "prise_le", nullable = false, updatable = false)
    private Instant priseLe;

    @Column(nullable = false, length = 255, updatable = false)
    private String chemin;
}
