package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Reglages du module Hotellerie. */
@Entity
@Table(name = "htl_reglage")
@Getter
@Setter
@NoArgsConstructor
public class ReglageHotel extends BaseEntity {

    @Column(name = "mode_extras")
    private String modeExtras = "NOTE_CHAMBRE";

    @Column(name = "heure_arrivee")
    private LocalTime heureArrivee = LocalTime.of(14, 0);

    @Column(name = "heure_depart")
    private LocalTime heureDepart = LocalTime.of(12, 0);

    @Column(name = "taxe_sejour")
    private BigDecimal taxeSejour = BigDecimal.ZERO;

    @Column(name = "reservation_en_ligne", nullable = false)
    private boolean reservationEnLigne;

    @Column(name = "code_public")
    private String codePublic;

    @Column(name = "acompte_pourcent")
    private BigDecimal acomptePourcent = BigDecimal.valueOf(30);

    @Column(name = "paiement_arrivee", nullable = false)
    private boolean paiementArrivee = true;

    @Column(name = "description_publique")
    private String descriptionPublique;

    @Column(name = "telephone_public")
    private String telephonePublic;

    @Column(name = "notifier_clients", nullable = false)
    private boolean notifierClients = true;
}
