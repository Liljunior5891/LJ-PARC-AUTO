package tg.parcauto.api.pointdevente.restauration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/** Table retenue par un client pour une date et une heure. */
@Entity
@Table(name = "pdv_reservation")
@Getter
@Setter
@NoArgsConstructor
public class Reservation extends BaseEntity {

    public enum Statut { PREVUE, ARRIVEE, ABSENTE, ANNULEE }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "table_id", nullable = false)
    private TableRestaurant table;

    @Column(nullable = false, length = 80)
    private String nom;

    @Column(length = 30)
    private String telephone;

    @Column(nullable = false)
    private int couverts;

    @Column(name = "date_heure", nullable = false)
    private Instant dateHeure;

    @Column(length = 255)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.PREVUE;
}
