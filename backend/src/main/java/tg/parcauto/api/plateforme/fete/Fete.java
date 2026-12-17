package tg.parcauto.api.plateforme.fete;

import java.time.LocalDate;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.stream.IntStream;

/** Fetes qui decorent la plateforme, avec le calcul de leur periode de decor. */
public enum Fete {
    NOUVEL_AN("Nouvel An", "Bonne année", false) {
        @Override
        Periode de(int annee) {
            return new Periode(LocalDate.of(annee - 1, 12, 29), LocalDate.of(annee, 1, 7));
        }
    },
    JOURNEE_FEMME("Journée de la femme", "Bonne fête à toutes les femmes", false) {
        @Override
        Periode de(int annee) {
            return new Periode(LocalDate.of(annee, 3, 7), LocalDate.of(annee, 3, 8));
        }
    },
    PAQUES("Pâques", "Joyeuses Pâques", false) {
        @Override
        Periode de(int annee) {
            LocalDate paques = dimanchePaques(annee);
            return new Periode(paques.minusDays(2), paques.plusDays(1));
        }
    },
    FETE_NATIONALE("Fête nationale du Togo", "Bonne fête de l'Indépendance", false) {
        @Override
        Periode de(int annee) {
            return new Periode(LocalDate.of(annee, 4, 24), LocalDate.of(annee, 4, 28));
        }
    },
    FETE_TRAVAIL("Fête du Travail", "Bonne fête du Travail", false) {
        @Override
        Periode de(int annee) {
            return new Periode(LocalDate.of(annee, 4, 30), LocalDate.of(annee, 5, 1));
        }
    },
    RAMADAN("Ramadan", "Ramadan Moubarak", true) {
        @Override
        Periode de(int annee) {
            return new Periode(hegire(annee, 9, 1), hegire(annee, 10, 1).minusDays(1));
        }
    },
    AID_FITR("Aïd el-Fitr (fin du Ramadan)", "Aïd Moubarak", true) {
        @Override
        Periode de(int annee) {
            LocalDate aid = hegire(annee, 10, 1);
            return new Periode(aid, aid.plusDays(2));
        }
    },
    TABASKI("Tabaski (Aïd el-Adha)", "Bonne fête de Tabaski", true) {
        @Override
        Periode de(int annee) {
            LocalDate tabaski = hegire(annee, 12, 10);
            return new Periode(tabaski.minusDays(3), tabaski.plusDays(2));
        }
    },
    NOEL("Noël", "Joyeux Noël", false) {
        @Override
        Periode de(int annee) {
            return new Periode(LocalDate.of(annee, 12, 10), LocalDate.of(annee, 12, 28));
        }
    };

    public record Periode(LocalDate debut, LocalDate fin) {
        boolean contient(LocalDate jour) {
            return !jour.isBefore(debut) && !jour.isAfter(fin);
        }

        long jours() {
            return ChronoUnit.DAYS.between(debut, fin) + 1;
        }
    }

    private final String libelle;
    private final String souhait;
    /** Fixee par la lune : le calcul peut s'ecarter d'un jour ou deux de la date annoncee. */
    private final boolean lunaire;

    Fete(String libelle, String souhait, boolean lunaire) {
        this.libelle = libelle;
        this.souhait = souhait;
        this.lunaire = lunaire;
    }

    /** Periode de decor d'une annee : de l'hegire pour les fetes lunaires, civile pour les autres. */
    abstract Periode de(int annee);

    public String libelle() {
        return libelle;
    }

    public boolean lunaire() {
        return lunaire;
    }

    public String souhait(Periode p) {
        return this == NOUVEL_AN ? souhait + " " + p.fin().getYear() : souhait;
    }

    /** Periode en cours ce jour-la ou, a defaut, la prochaine. */
    public Periode periode(LocalDate jour, int decalage) {
        int annee = lunaire ? HijrahDate.from(jour).get(ChronoField.YEAR) : jour.getYear();
        return IntStream.rangeClosed(annee - 1, annee + 2).mapToObj(this::de)
                .map(p -> new Periode(p.debut().plusDays(decalage), p.fin().plusDays(decalage)))
                .filter(p -> !p.fin().isBefore(jour))
                .findFirst().orElseThrow();
    }

    private static LocalDate hegire(int annee, int mois, int jour) {
        return LocalDate.from(HijrahDate.of(annee, mois, jour));
    }

    /** Algorithme de Meeus pour le calendrier gregorien. */
    private static LocalDate dimanchePaques(int annee) {
        int a = annee % 19;
        int b = annee / 100;
        int c = annee % 100;
        int h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
        int l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7;
        int n = h + l - 7 * ((a + 11 * h + 22 * l) / 451) + 114;
        return LocalDate.of(annee, n / 31, n % 31 + 1);
    }
}
