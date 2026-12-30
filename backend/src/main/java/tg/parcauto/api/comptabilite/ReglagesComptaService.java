package tg.parcauto.api.comptabilite;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Reglages de la comptabilite : date de depart et TVA.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReglagesComptaService {

    /** Avant toute operation : le taux d'origine vaut depuis toujours. */
    private static final LocalDate ORIGINE = LocalDate.of(1970, 1, 1);

    private final MoteurComptable moteur;
    private final TauxTvaRepository taux;

    /** {@code tvaDepuis} : jour ou la TVA change, a l'enregistrement seulement ; aujourd'hui par defaut. */
    public record Reglages(@NotNull LocalDate dateDebut, boolean assujettiTva,
                           @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tauxTva, LocalDate tvaDepuis) {
    }

    public Reglages reglages() {
        ReglageCompta r = moteur.reglage();
        return new Reglages(r.getDateDebut(), r.isAssujettiTva(), r.getTauxTva(), null);
    }

    public Reglages modifierReglages(Reglages requete) {
        ReglageCompta r = moteur.reglage();
        BigDecimal avant = r.tauxApplique();
        r.setDateDebut(requete.dateDebut());
        r.setAssujettiTva(requete.assujettiTva());
        r.setTauxTva(requete.tauxTva());
        if (r.tauxApplique().compareTo(avant) != 0) {
            changerTaux(avant, r.tauxApplique(), requete.tvaDepuis());
        } else if (requete.tvaDepuis() != null) {
            deplacerDernierChangement(avant, requete.tvaDepuis());
        }
        return reglages();
    }

    /** Meme taux, autre date : le dernier changement de TVA avait ete enregistre au mauvais jour. */
    private void deplacerDernierChangement(BigDecimal actuel, LocalDate depuis) {
        TauxTva dernier = taux.findAllByOrderByDepuisDesc().stream().findFirst().orElseThrow(() -> new BusinessException(
                "La TVA n'a jamais change : la date ne sert que si vous modifiez le taux ou l'assujettissement"));
        if (!dernier.getDepuis().equals(depuis)) {
            taux.deleteAllInBatch(List.of(dernier));
            changerTaux(actuel, actuel, depuis);
        }
    }

    /** Les operations d'avant la date d'effet gardent leur TVA, meme si elles sont reprises plus tard. */
    private void changerTaux(BigDecimal avant, BigDecimal apres, LocalDate depuis) {
        LocalDate aujourdhui = LocalDate.now(SourcesComptables.FUSEAU);
        LocalDate effet = depuis == null ? aujourdhui : depuis;
        if (effet.isAfter(aujourdhui) || !effet.isAfter(ORIGINE)) {
            throw new BusinessException("La nouvelle TVA s'applique au plus tard aujourd'hui");
        }
        List<TauxTva> connus = taux.findAllByOrderByDepuisDesc();
        if (connus.isEmpty()) {
            taux.save(new TauxTva(ORIGINE, avant));
        }
        taux.deleteAllInBatch(connus.stream().filter(t -> !t.getDepuis().isBefore(effet)).toList());
        taux.save(new TauxTva(effet, apres));
    }
}
