package tg.parcauto.api.presence;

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

import java.time.LocalDate;

/** Absence autorisee d'un employe, en jours entiers, bornes comprises : il n'est ni attendu ni absent. */
@Entity
@Table(name = "pres_conge")
@Getter
@Setter
@NoArgsConstructor
public class CongePresence extends BaseEntity {

    public enum Type {
        CONGE("Congé"), PERMISSION("Permission"), MALADIE("Maladie"), AUTRE("Autre absence autorisée");

        private final String libelle;

        Type(String libelle) {
            this.libelle = libelle;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employe_id")
    private EmployePresence employe;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(nullable = false)
    private LocalDate du;

    @Column(nullable = false)
    private LocalDate au;

    @Column(length = 255)
    private String motif;

    public boolean couvre(LocalDate jour) {
        return !jour.isBefore(du) && !jour.isAfter(au);
    }
}
