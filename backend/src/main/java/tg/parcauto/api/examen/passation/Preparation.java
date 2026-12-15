package tg.parcauto.api.examen.passation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/**
 * Sujet telecharge a l'avance par un eleve, pour composer sans internet : l'ordre de ses
 * questions et de ses choix est tire ici, puis repris tel quel par sa copie au demarrage.
 */
@Entity
@Table(name = "exa_preparation")
@Getter
@Setter
@NoArgsConstructor
public class Preparation extends BaseEntity {

    @Column(name = "examen_id", nullable = false, updatable = false)
    private Long examenId;

    @Column(name = "eleve_id", nullable = false, updatable = false)
    private Long eleveId;

    @Column(name = "ordre_questions", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String ordreQuestions;

    @Column(name = "ordre_choix", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String ordreChoix;

    @Column(nullable = false, length = 44, updatable = false)
    private String secret;

    @Column(name = "preparee_le", nullable = false, updatable = false)
    private Instant prepareeLe;
}
