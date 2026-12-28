package tg.parcauto.api.comptabilite;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Reglages de la comptabilite : date de depart et TVA.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReglagesComptaService {

    private final MoteurComptable moteur;

    public record Reglages(@NotNull LocalDate dateDebut, boolean assujettiTva,
                           @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tauxTva) {
    }

    public Reglages reglages() {
        ReglageCompta r = moteur.reglage();
        return new Reglages(r.getDateDebut(), r.isAssujettiTva(), r.getTauxTva());
    }

    public Reglages modifierReglages(Reglages requete) {
        ReglageCompta r = moteur.reglage();
        r.setDateDebut(requete.dateDebut());
        r.setAssujettiTva(requete.assujettiTva());
        r.setTauxTva(requete.tauxTva());
        return reglages();
    }
}
