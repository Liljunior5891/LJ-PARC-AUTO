package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Certificat ou attestation delivre : le registre garde son numero, pour le reimprimer. */
@Entity
@Table(name = "ecl_document")
@Getter
@Setter
@NoArgsConstructor
public class DocumentEcole extends BaseEntity {

    @Column
    private String numero;

    @Column
    private String type;

    @Column(name = "inscription_id")
    private Long inscriptionId;

    @Column(name = "delivre_le")
    private LocalDate delivreLe;

    @Column(name = "delivre_par")
    private String delivrePar;
}
