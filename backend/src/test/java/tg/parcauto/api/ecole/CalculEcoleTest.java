package tg.parcauto.api.ecole;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CalculEcoleTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void moyennesCoefficientsEtRangs() {
        // Maths coef 4 : devoir 12/20 + composition 16/20 (poids 1/1) -> 14 ; Francais coef 2 : interro 9/10 -> 18.
        List<CalculNotes.Eval> evals = List.of(
                new CalculNotes.Eval(1L, 100L, false, d("20"), d("1")),
                new CalculNotes.Eval(2L, 100L, true, d("20"), d("1")),
                new CalculNotes.Eval(3L, 200L, false, d("10"), d("1")));
        List<CalculNotes.Note> notes = List.of(
                new CalculNotes.Note(1L, 1L, d("12")), new CalculNotes.Note(2L, 1L, d("16")), new CalculNotes.Note(3L, 1L, d("9")),
                // Eleve 2 : 14 partout (meme moyenne que l'eleve 3) ; eleve 3 absent au devoir (null) : composition seule.
                new CalculNotes.Note(1L, 2L, d("14")), new CalculNotes.Note(2L, 2L, d("14")), new CalculNotes.Note(3L, 2L, d("7")),
                new CalculNotes.Note(1L, 3L, null), new CalculNotes.Note(2L, 3L, d("14")), new CalculNotes.Note(3L, 3L, d("7")));
        List<CalculNotes.Resultat> r = CalculNotes.resultats(List.of(1L, 2L, 3L, 4L), evals, notes,
                Map.of(100L, d("4"), 200L, d("2")), d("1"), d("1"));
        assertThat(r.get(0).matieres().get(100L).moyenne()).isEqualByComparingTo("14");
        assertThat(r.get(0).moyenne()).isEqualByComparingTo("15.33");
        assertThat(r.get(0).rang()).isEqualTo(1);
        assertThat(r.get(1).moyenne()).isEqualByComparingTo("14");
        assertThat(r.get(1).rang()).isEqualTo(2);
        assertThat(r.get(2).rang()).isEqualTo(2);
        // Sans aucune note : pas de moyenne ni de rang.
        assertThat(r.get(3).moyenne()).isNull();
        assertThat(r.get(3).rang()).isNull();
    }

    @Test
    void compensationSemestrielle() {
        Map<Long, CalculNotes.MoyenneMatiere> m = Map.of(
                1L, new CalculNotes.MoyenneMatiere(1L, d("1"), null, null, d("8")),
                2L, new CalculNotes.MoyenneMatiere(2L, d("1"), null, null, d("13")));
        CalculNotes.ResultatSemestre s = CalculNotes.semestre(List.of(
                new CalculNotes.Ue(10L, "UE1", "Fondamentaux", d("6"), List.of(1L)),
                new CalculNotes.Ue(11L, "UE2", "Methodes", d("6"), List.of(2L))), m);
        assertThat(s.moyenne()).isEqualByComparingTo("10.5");
        assertThat(s.valide()).isTrue();
        assertThat(s.creditsAcquis()).isEqualByComparingTo("12");
        assertThat(s.ues().get(0).parCompensation()).isTrue();

        CalculNotes.ResultatSemestre echec = CalculNotes.semestre(List.of(
                new CalculNotes.Ue(10L, "UE1", "Fondamentaux", d("8"), List.of(1L)),
                new CalculNotes.Ue(11L, "UE2", "Methodes", d("4"), List.of(2L))), m);
        assertThat(echec.valide()).isFalse();
        assertThat(echec.creditsAcquis()).isEqualByComparingTo("4");
    }

    @Test
    void echeancierRemiseEtRetard() {
        FraisScolarite inscription = frais("Inscription", "20000", LocalDate.of(2026, 9, 15));
        FraisScolarite t1 = frais("1re tranche", "50000", LocalDate.of(2026, 10, 31));
        FraisScolarite t2 = frais("2e tranche", "50000", LocalDate.of(2027, 1, 31));
        // Remise 30 000 sur la derniere tranche ; 40 000 payes : inscription soldee, 20 000 sur la 1re tranche.
        ScolariteService.Situation s = ScolariteService.echeancier(List.of(t2, inscription, t1), d("30000"), d("40000"),
                LocalDate.of(2026, 12, 1));
        assertThat(s.du()).isEqualByComparingTo("90000");
        assertThat(s.reste()).isEqualByComparingTo("50000");
        assertThat(s.enRetard()).isEqualByComparingTo("30000");
        assertThat(s.echeances().get(2).montant()).isEqualByComparingTo("20000");
        assertThat(ParentService.normaliser("+228 90 12 34 56")).isEqualTo("90123456");
        assertThat(ParentService.normaliser("90-12-34-56")).isEqualTo("90123456");
    }

    private static FraisScolarite frais(String libelle, String montant, LocalDate echeance) {
        FraisScolarite f = new FraisScolarite();
        f.setLibelle(libelle);
        f.setMontant(new BigDecimal(montant));
        f.setEcheance(echeance);
        return f;
    }
}
