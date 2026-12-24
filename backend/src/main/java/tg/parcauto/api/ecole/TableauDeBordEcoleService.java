package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Tableau de bord de la direction : effectifs, scolarite, presence, resultats par classe. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TableauDeBordEcoleService {

    private static final int JOURS_MAX = 370;

    private final ScolariteService scolarite;
    private final InscriptionEcoleRepository inscriptions;
    private final PaiementScolariteRepository paiements;
    private final AbsenceEleveRepository absences;
    private final SanctionRepository sanctions;
    private final PreinscriptionRepository preinscriptions;
    private final PointageEcoleService pointages;
    private final BibliothequeService bibliotheque;
    private final NotesService notes;
    private final StructureService structure;

    public record Jour(LocalDate date, BigDecimal encaisse, long absences) {
    }

    public record LigneClasse(Long id, String nom, int effectif, int filles, int garcons, BigDecimal du, BigDecimal paye, BigDecimal reste,
                              BigDecimal enRetard, BigDecimal moyenne, long heuresAbsence) {
    }

    public record Impaye(Long inscriptionId, String eleve, String classe, BigDecimal enRetard, String telephoneParent) {
    }

    public record Tableau(int effectif, int filles, int garcons, int nouveaux, int redoublants, BigDecimal du, BigDecimal paye, BigDecimal reste,
                          BigDecimal enRetard, int elevesEnRetard, BigDecimal encaisse, long absences, long retards, long sanctions,
                          int presentsAujourdhui, int retardsAujourdhui, long preinscriptions, long livresEnRetard, List<Jour> parJour,
                          List<LigneClasse> classes, List<Impaye> impayes) {
    }

    public Tableau lire(Long anneeId, Long periodeId, LocalDate du, LocalDate au) {
        if (au.isBefore(du) || du.plusDays(JOURS_MAX).isBefore(au)) {
            throw new BusinessException("Choisissez une periode d'un an au plus");
        }
        AnneeScolaire annee = structure.annee(anneeId);
        List<ScolariteService.InscriptionVue> actives = scolarite.vues(inscriptions.findByAnneeIdAndStatutNot(anneeId, "ANNULEE")).stream()
                .filter(i -> "ACTIVE".equals(i.statut())).toList();
        List<Long> eleveIds = actives.stream().map(ScolariteService.InscriptionVue::eleveId).toList();
        // Un eleve parti a paye : son argent compte dans l'encaisse de la periode.
        var deLAnnee = inscriptions.findByAnneeIdAndStatutNot(anneeId, "ANNULEE").stream().map(InscriptionEcole::getId).collect(Collectors.toSet());
        Map<LocalDate, BigDecimal> encaisseParJour = paiements.findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(du, au).stream()
                .filter(p -> "VALIDE".equals(p.getStatut()) && deLAnnee.contains(p.getInscriptionId()))
                .collect(Collectors.toMap(PaiementScolarite::getDatePaiement, PaiementScolarite::getMontant, BigDecimal::add));
        List<AbsenceEleve> abs = absences.findByEleveIdInAndDateAbsenceBetween(eleveIds, du, au);
        List<AbsenceEleve> manquees = abs.stream().filter(a -> "ABSENCE".equals(a.getType())).toList();
        Map<LocalDate, Long> absentsParJour = manquees.stream().collect(Collectors.groupingBy(AbsenceEleve::getDateAbsence,
                Collectors.mapping(AbsenceEleve::getEleveId, Collectors.collectingAndThen(Collectors.toSet(), s -> (long) s.size()))));
        List<Jour> jours = new ArrayList<>();
        for (LocalDate j = du; !j.isAfter(au); j = j.plusDays(1)) {
            jours.add(new Jour(j, encaisseParJour.getOrDefault(j, BigDecimal.ZERO), absentsParJour.getOrDefault(j, 0L)));
        }
        Map<Long, Integer> minutes = manquees.stream().collect(Collectors.groupingBy(AbsenceEleve::getClasseId,
                Collectors.summingInt(AbsenceEleve::getMinutes)));
        List<LigneClasse> lignes = actives.stream().collect(Collectors.groupingBy(ScolariteService.InscriptionVue::classeId)).entrySet().stream()
                .map(x -> {
                    List<ScolariteService.InscriptionVue> l = x.getValue();
                    return new LigneClasse(x.getKey(), l.get(0).classe(), l.size(), sexe(l, "F"), sexe(l, "M"),
                            somme(l, ScolariteService.Situation::du), somme(l, ScolariteService.Situation::paye),
                            somme(l, ScolariteService.Situation::reste), somme(l, ScolariteService.Situation::enRetard),
                            periodeId == null ? null : notes.synthese(x.getKey(), periodeId).moyenneClasse(),
                            Math.round(minutes.getOrDefault(x.getKey(), 0) / 60f));
                }).sorted(Comparator.comparing(LigneClasse::nom, Comparator.nullsLast(String::compareTo))).toList();
        List<Impaye> impayes = actives.stream().filter(i -> i.situation().enRetard().signum() > 0)
                .sorted(Comparator.comparing((ScolariteService.InscriptionVue i) -> i.situation().enRetard()).reversed()).limit(6)
                .map(i -> new Impaye(i.id(), i.eleve(), i.classe(), i.situation().enRetard(), i.telephoneParent())).toList();
        PointageEcoleService.Journee aujourdhui = pointages.journee(annee.getEtablissementId(), LocalDate.now(ScolariteService.FUSEAU), null);
        return new Tableau(actives.size(), sexe(actives, "F"), sexe(actives, "M"),
                (int) actives.stream().filter(ScolariteService.InscriptionVue::nouveau).count(),
                (int) actives.stream().filter(ScolariteService.InscriptionVue::redoublant).count(),
                somme(actives, ScolariteService.Situation::du), somme(actives, ScolariteService.Situation::paye),
                somme(actives, ScolariteService.Situation::reste), somme(actives, ScolariteService.Situation::enRetard),
                (int) actives.stream().filter(i -> i.situation().enRetard().signum() > 0).count(),
                encaisseParJour.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add),
                absentsParJour.values().stream().mapToLong(Long::longValue).sum(),
                abs.size() - manquees.size(), sanctions.findByEleveIdInAndDateSanctionBetween(eleveIds, du, au).size(),
                aujourdhui.presents(), aujourdhui.retards(),
                preinscriptions.countByEtablissementIdAndStatut(annee.getEtablissementId(), "ATTENTE"),
                bibliotheque.emprunts(annee.getEtablissementId(), true).stream().filter(BibliothequeService.EmpruntVue::enRetard).count(),
                jours, lignes, impayes);
    }

    private static int sexe(List<ScolariteService.InscriptionVue> l, String sexe) {
        return (int) l.stream().filter(i -> sexe.equals(i.sexe())).count();
    }

    private static BigDecimal somme(List<ScolariteService.InscriptionVue> l, Function<ScolariteService.Situation, BigDecimal> champ) {
        return l.stream().map(i -> champ.apply(i.situation())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
