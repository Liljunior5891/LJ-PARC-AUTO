package tg.parcauto.api.presence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Semaine du lundi 10 au dimanche 16 novembre 2025 : lundi-samedi travailles, arrivee a 8 h. */
class CalendrierPresenceTest {

    private static final LocalDate LUNDI = LocalDate.of(2025, 11, 10);
    private static final LocalDate DIMANCHE = LUNDI.plusDays(6);

    private final EmployePresence employe = employe();

    private static EmployePresence employe() {
        EmployePresence e = new EmployePresence();
        e.setId(1L);
        e.setNom("Ama");
        return e;
    }

    private CongePresence conge(LocalDate du, LocalDate au) {
        CongePresence c = new CongePresence();
        c.setEmploye(employe);
        c.setType(CongePresence.Type.MALADIE);
        c.setDu(du);
        c.setAu(au);
        return c;
    }

    private static JourFerie ferie(LocalDate jour) {
        JourFerie f = new JourFerie();
        f.setJour(jour);
        f.setLibelle("Fête");
        return f;
    }

    private static PointagePresence pointage(LocalDate jour, LocalTime heure) {
        PointagePresence p = new PointagePresence();
        p.setJour(jour);
        p.setMode(PointagePresence.Mode.BORNE);
        p.setArriveeLe(jour.atTime(heure).atZone(PointageService.FUSEAU).toInstant());
        PointageService.calculerRetard(p, new ReglagePresence());
        return p;
    }

    @Test
    @DisplayName("Un jour férié et un congé ne comptent ni comme absence ni comme jour attendu")
    void semaine() {
        var calendrier = new CalendrierPresence(new ReglagePresence(), List.of(ferie(LUNDI)),
                List.of(conge(LUNDI, LUNDI.plusDays(2))));
        // Jeudi a l'heure, vendredi en retard, samedi absent.
        var pointages = Map.of(LUNDI.plusDays(3), pointage(LUNDI.plusDays(3), LocalTime.of(7, 55)),
                LUNDI.plusDays(4), pointage(LUNDI.plusDays(4), LocalTime.of(8, 30)));
        var bilan = HistoriquePresenceService.bilan(employe, LUNDI, DIMANCHE, pointages, calendrier);

        assertThat(bilan.totaux()).isEqualTo(new HistoriquePresenceService.Totaux(3, 2, 1, 30, 1, 2, 33));
        assertThat(bilan.jours()).extracting(HistoriquePresenceService.LigneHistorique::statut).containsExactly(
                JourPresenceService.Statut.REPOS, JourPresenceService.Statut.ABSENT, JourPresenceService.Statut.EN_RETARD,
                JourPresenceService.Statut.A_L_HEURE, JourPresenceService.Statut.CONGE, JourPresenceService.Statut.CONGE,
                JourPresenceService.Statut.FERIE);
        assertThat(CongesService.jours(LUNDI, LUNDI.plusDays(2), calendrier)).isEqualTo(2);
    }

    @Test
    @DisplayName("Venu un jour de permission : présent sans retard, et le retard revient si la permission est supprimée")
    void retardExcuse() {
        PointagePresence p = pointage(LUNDI, LocalTime.of(13, 0));
        var avec = new CalendrierPresence(new ReglagePresence(), List.of(), List.of(conge(LUNDI, LUNDI)));
        var sans = new CalendrierPresence(new ReglagePresence(), List.of(), List.of());

        assertThat(HistoriquePresenceService.bilan(employe, LUNDI, LUNDI, Map.of(LUNDI, p), avec).totaux())
                .isEqualTo(new HistoriquePresenceService.Totaux(0, 1, 0, 0, 0, 0, 100));
        assertThat(avec.apresLimite(1L, p)).isFalse();
        assertThat(sans.retard(1L, p)).isEqualTo(300);
        assertThat(sans.apresLimite(1L, p)).isTrue();
    }
}
