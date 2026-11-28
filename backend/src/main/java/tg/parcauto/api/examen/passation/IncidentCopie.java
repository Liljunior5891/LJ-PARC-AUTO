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
 * Evenement du journal d'une copie : sortie de l'ecran, sortie du plein ecran,
 * copier-coller tente, perte et retour du reseau, deblocage, temps ajoute...
 */
@Entity
@Table(name = "exa_incident")
@Getter
@Setter
@NoArgsConstructor
public class IncidentCopie extends BaseEntity {

    /** Types qui comptent comme une sortie de l'examen. */
    public static final java.util.Set<String> SORTIES = java.util.Set.of("SORTIE_ECRAN", "SORTIE_PLEIN_ECRAN");

    @Column(name = "copie_id", nullable = false, updatable = false)
    private Long copieId;

    /** Cle tiree par l'appareil : renvoye apres une coupure, l'incident n'est compte qu'une fois. */
    @Column(nullable = false, length = 40, updatable = false)
    private String cle;

    @Column(nullable = false, length = 25)
    private String type;

    @Column(name = "survenu_le", nullable = false)
    private Instant survenuLe;

    @Column(length = 255)
    private String detail;
}
