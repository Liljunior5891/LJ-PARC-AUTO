package tg.parcauto.api.examen.correction;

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
 * Correction d'une copie par un correcteur. Tour 1 en correction simple ;
 * tours 1 et 2 par deux correcteurs differents en double correction ; tour 3
 * pour l'arbitrage quand leurs notes s'ecartent trop.
 */
@Entity
@Table(name = "exa_correction")
@Getter
@Setter
@NoArgsConstructor
public class Correction extends BaseEntity {

    @Column(name = "copie_id", nullable = false, updatable = false)
    private Long copieId;

    @Column(nullable = false, updatable = false)
    private int tour;

    @Column(name = "correcteur_id", nullable = false)
    private Long correcteurId;

    /** Points et commentaire par question, en JSON : {"12":{"points":1.5,"commentaire":"..."}}. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String points = "{}";

    @Column(precision = 8, scale = 2)
    private BigDecimal total;

    @Column(nullable = false)
    private boolean terminee;

    @Column(name = "terminee_le")
    private Instant termineeLe;
}
