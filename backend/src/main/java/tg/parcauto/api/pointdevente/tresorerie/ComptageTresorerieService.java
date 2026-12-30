package tg.parcauto.api.pointdevente.tresorerie;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.caisse.Coupure;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Comptage des especes par coupure, et explication exigee quand un ecart apparait.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ComptageTresorerieService {

    private final ReglagePdvService reglages;

    public record Ligne(@NotNull BigDecimal valeur, @NotNull @PositiveOrZero Integer quantite) {
    }

    public record CoupureDto(BigDecimal valeur, int quantite, BigDecimal montant) {
    }

    /** Un ecart au-dela de la tolerance reglee doit etre explique. */
    String exigerJustification(BigDecimal ecart, String texte, String message) {
        String propre = texte == null || texte.isBlank() ? null : texte.trim();
        if (ecart.abs().compareTo(reglages.lire().ecartTolere()) > 0 && propre == null) {
            throw new BusinessException(message + " (" + entier(ecart) + " F)");
        }
        return propre;
    }

    /** Especes comptees : le detail des coupures, vide si l'administrateur a choisi le montant total. */
    record Comptage(List<CoupureTresorerie> coupures, BigDecimal total) {
    }

    /** Meme reglage que l'ouverture et la fermeture des caisses : billettage, ou montant total. */
    Comptage compter(List<Ligne> billettage, BigDecimal montant, CoupureTresorerie.Moment moment) {
        if (!reglages.lire().comptageParBillettage() && montant != null) {
            return new Comptage(List.of(), tg.parcauto.api.common.Arrondis.francs(montant));
        }
        if (billettage == null) {
            throw new BusinessException("Comptez les especes coupure par coupure");
        }
        List<CoupureTresorerie> coupures = coupures(billettage, moment);
        return new Comptage(coupures, total(coupures));
    }

    private static List<CoupureTresorerie> coupures(List<Ligne> lignes, CoupureTresorerie.Moment moment) {
        Set<BigDecimal> vues = new HashSet<>();
        List<CoupureTresorerie> resultat = new ArrayList<>();
        for (Ligne l : lignes) {
            BigDecimal valeur = Coupure.VALEURS.stream().filter(v -> v.compareTo(l.valeur()) == 0).findFirst()
                    .orElseThrow(() -> new BusinessException("Coupure inconnue : " + entier(l.valeur()) + " F"));
            if (!vues.add(valeur)) {
                throw new BusinessException("La coupure de " + entier(valeur) + " F figure deux fois");
            }
            if (l.quantite() > 0) {
                resultat.add(new CoupureTresorerie(moment, valeur, l.quantite()));
            }
        }
        return resultat;
    }

    private static BigDecimal total(List<CoupureTresorerie> coupures) {
        return coupures.stream().map(CoupureTresorerie::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static List<CoupureDto> coupuresDto(List<CoupureTresorerie> toutes, CoupureTresorerie.Moment moment) {
        return toutes.stream().filter(c -> c.getMoment() == moment)
                .sorted(Comparator.comparing(CoupureTresorerie::getValeur).reversed())
                .map(c -> new CoupureDto(c.getValeur(), c.getQuantite(), c.montant())).toList();
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue()).replace(' ', ' ');
    }
}
