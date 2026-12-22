package tg.parcauto.api.hotel;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Prix des nuits d'un sejour, sans base de donnees. Pour chaque nuit : la saison
 * propre au type de chambre, sinon une saison pour tous les types, sinon le prix
 * du week-end (nuits du vendredi et du samedi) s'il est fixe, sinon le prix de la nuit.
 */
public final class TarifsHotel {

    private TarifsHotel() {
    }

    public record Nuit(LocalDate date, BigDecimal prix, String tarif) {
    }

    public static List<Nuit> nuits(TypeChambre type, List<Saison> saisons, LocalDate arrivee, LocalDate depart) {
        List<Nuit> l = new ArrayList<>();
        for (LocalDate d = arrivee; d.isBefore(depart); d = d.plusDays(1)) {
            l.add(nuit(type, saisons, d));
        }
        return l;
    }

    static Nuit nuit(TypeChambre type, List<Saison> saisons, LocalDate d) {
        Saison propre = null;
        Saison generale = null;
        for (Saison s : saisons) {
            if (d.isBefore(s.getDebut()) || d.isAfter(s.getFin())) {
                continue;
            }
            if (type.getId() != null && type.getId().equals(s.getTypeId())) {
                propre = s;
            } else if (s.getTypeId() == null) {
                generale = s;
            }
        }
        Saison s = propre != null ? propre : generale;
        if (s != null) {
            return new Nuit(d, s.getPrixNuit(), s.getNom());
        }
        boolean weekend = d.getDayOfWeek() == DayOfWeek.FRIDAY || d.getDayOfWeek() == DayOfWeek.SATURDAY;
        if (weekend && type.getPrixWeekend() != null) {
            return new Nuit(d, type.getPrixWeekend(), "Week-end");
        }
        return new Nuit(d, type.getPrixNuit(), "Standard");
    }

    public static BigDecimal total(List<Nuit> nuits) {
        return nuits.stream().map(Nuit::prix).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Taxe de sejour : par nuit et par adulte. */
    public static BigDecimal taxe(BigDecimal parNuitEtAdulte, int nuits, int adultes) {
        if (parNuitEtAdulte == null || parNuitEtAdulte.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return parNuitEtAdulte.multiply(BigDecimal.valueOf((long) nuits * Math.max(adultes, 1)));
    }

    /** Acompte demande en ligne, arrondi a la centaine superieure. */
    public static BigDecimal acompte(BigDecimal total, BigDecimal pourcent) {
        if (pourcent == null || pourcent.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal a = total.multiply(pourcent).divide(BigDecimal.valueOf(100), 0, RoundingMode.UP);
        BigDecimal cent = BigDecimal.valueOf(100);
        a = a.divide(cent, 0, RoundingMode.UP).multiply(cent);
        return a.min(total);
    }
}
