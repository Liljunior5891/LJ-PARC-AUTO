package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Tache de menage ou de maintenance d'une chambre. */
@Entity
@Table(name = "htl_tache")
@Getter
@Setter
@NoArgsConstructor
public class TacheHotel extends BaseEntity {

    @Column(name = "chambre_id")
    private Long chambreId;

    @Column(name = "type")
    private String type;

    @Column(name = "description")
    private String description;

    @Column(name = "statut")
    private String statut = "A_FAIRE";

    @Column(name = "assignee")
    private String assignee;

    @Column(name = "faite_le")
    private Instant faiteLe;

    @Column(name = "faite_par")
    private String faitePar;
}
