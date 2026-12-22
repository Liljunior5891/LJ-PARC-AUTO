package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Extra mis sur la note du sejour ; locationId : location de la Flotte. */
@Entity
@Table(name = "htl_extra")
@Getter
@Setter
@NoArgsConstructor
public class ExtraSejour extends BaseEntity {

    @Column(name = "reservation_id")
    private Long reservationId;

    @Column(name = "date_extra")
    private LocalDate dateExtra;

    @Column(name = "libelle")
    private String libelle;

    @Column(name = "quantite")
    private BigDecimal quantite = BigDecimal.ONE;

    @Column(name = "prix_unitaire")
    private BigDecimal prixUnitaire;

    @Column(name = "montant")
    private BigDecimal montant;

    @Column(name = "location_id")
    private Long locationId;

    @Column(name = "statut")
    private String statut = "VALIDE";

    @Column(name = "auteur")
    private String auteur;
}
