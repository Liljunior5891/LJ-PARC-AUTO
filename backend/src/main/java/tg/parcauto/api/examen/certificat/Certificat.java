package tg.parcauto.api.examen.certificat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Certificat de reussite d'une copie : delivre a la publication des notes, il se
 * verifie sur une page publique grace au code imprime sous son QR.
 */
@Entity
@Table(name = "exa_certificat")
@Getter
@Setter
@NoArgsConstructor
public class Certificat extends BaseEntity {

    @Column(name = "examen_id", nullable = false, updatable = false)
    private Long examenId;

    @Column(name = "copie_id", nullable = false, updatable = false)
    private Long copieId;

    @Column(name = "eleve_id", nullable = false, updatable = false)
    private Long eleveId;

    @Column(nullable = false, length = 16, updatable = false)
    private String code;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal note;

    @Column(name = "delivre_le", nullable = false)
    private Instant delivreLe;

    @Column(nullable = false)
    private boolean revoque;
}
