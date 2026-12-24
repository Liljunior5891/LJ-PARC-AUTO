package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Piece jointe a une preinscription ; le fichier est dans le stockage des documents. */
@Entity
@Table(name = "ecl_preinscription_piece")
@Getter
@Setter
@NoArgsConstructor
public class PiecePreinscription extends BaseEntity {

    @Column(name = "preinscription_id")
    private Long preinscriptionId;

    @Column
    private String nom;

    @Column
    private String chemin;
}
