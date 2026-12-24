package tg.parcauto.api.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Chambre et son etat de menage. */
@Entity
@Table(name = "htl_chambre")
@Getter
@Setter
@NoArgsConstructor
public class Chambre extends BaseEntity {

    @Column(name = "numero")
    private String numero;

    @Column(name = "type_id")
    private Long typeId;

    @Column(name = "etage")
    private String etage;

    @Column(name = "etat")
    private String etat = "PROPRE";

    @Column(name = "note")
    private String note;

    @Column(name = "actif", nullable = false)
    private boolean actif = true;

    /** Jeton du code QR pose dans la chambre : il suffit a commander au restaurant. Jamais montre a la reception. */
    @Column(name = "jeton_qr", nullable = false, length = 40)
    private String jetonQr = tg.parcauto.api.pointdevente.restauration.TableRestaurant.nouveauJeton();
}
