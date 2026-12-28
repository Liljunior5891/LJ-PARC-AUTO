package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ce que le parent voit d'un enfant : bulletins publies, absences, emploi du temps,
 * cahier de texte et scolarite.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SuiviEnfantService {

    private final PeriodeRepository periodes;
    private final PublicationBulletinRepository publications;
    private final InscriptionEcoleRepository inscriptions;
    private final ScolariteService scolarite;
    private final NotesService notes;
    private final VieScolaireService vieScolaire;
    private final EmploiDuTempsService edt;
    private final CahierTexteService cahier;
    private final PointageEcoleService pointages;
    private final ReglagesEcoleService reglages;
    private final tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient payGate;
    private final EnfantsParentService enfantsParent;

    public record PeriodePubliee(Long periodeId, String libelle) {
    }

    /** {@code scolarites} : la derniere inscription, precedee des annees qui restent a solder. */
    public record Suivi(EnfantsParentService.Enfant enfant, List<ScolariteService.InscriptionVue> scolarites, List<PeriodePubliee> bulletins,
                        List<VieScolaireService.AbsenceVue> absences, List<EmploiDuTempsService.CoursVue> emploiDuTemps,
                        List<CahierTexteService.Vue> cahier, List<PointageEcoleService.PassageEnfant> pointages, boolean paiementEnLigne) {
    }

    /** Tout ce que le parent voit d'un enfant (le sien uniquement). */
    @Transactional(readOnly = true)
    public Suivi suivi(Long parentId, Long eleveId) {
        Eleve e = enfantsParent.enfant(parentId, eleveId);
        EnfantsParentService.Enfant enf = enfantsParent.profil(parentId).enfants().stream().filter(x -> x.id().equals(eleveId)).findFirst().orElseThrow();
        List<ScolariteService.InscriptionVue> toutes = scolarite.vues(actives(eleveId));
        List<ScolariteService.InscriptionVue> aSuivre = toutes.stream()
                .filter(i -> i == toutes.get(0) || i.situation().reste().signum() > 0)
                .sorted(Comparator.comparing(ScolariteService.InscriptionVue::id)).toList();
        // Bulletins de toutes ses classes : ceux de l'annee passee restent lisibles apres la reinscription.
        List<PeriodePubliee> pub = publications.findByClasseIdIn(classesDe(e)).stream()
                .map(PublicationBulletin::getPeriodeId).distinct().map(id -> periodes.findById(id).orElseThrow())
                .sorted(Comparator.comparing(Periode::getDebut).reversed()).map(p -> new PeriodePubliee(p.getId(), p.getLibelle())).toList();
        List<EmploiDuTempsService.CoursVue> cours = List.of();
        List<CahierTexteService.Vue> lecons = List.of();
        if (e.getClasseId() != null) {
            cours = edt.cours(e.getClasseId(), null, null);
            java.time.LocalDate auj = java.time.LocalDate.now(ScolariteService.FUSEAU);
            lecons = cahier.lister(e.getClasseId(), auj.minusDays(30), auj);
        }
        List<VieScolaireService.AbsenceVue> abs = vieScolaire.absencesDe(eleveId).stream().limit(100).toList();
        return new Suivi(enf, aSuivre, pub, abs, cours, lecons, pointages.derniers(eleveId),
                payGate.actif() && reglages.reglage().isPaiementEnLigne());
    }

    @Transactional(readOnly = true)
    public NotesService.Bulletin bulletin(Long parentId, Long eleveId, Long periodeId) {
        Eleve e = enfantsParent.enfant(parentId, eleveId);
        Long classeId = classesDe(e).stream().filter(c -> publications.existsByClasseIdAndPeriodeId(c, periodeId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ce bulletin n'est pas encore publie"));
        return notes.bulletin(eleveId, classeId, periodeId);
    }

    @Transactional(readOnly = true)
    public List<ScolariteService.PaiementVue> paiements(Long parentId, Long eleveId) {
        enfantsParent.enfant(parentId, eleveId);
        return actives(eleveId).stream().flatMap(i -> scolarite.paiementsDe(i.getId()).stream()).toList();
    }

    private List<InscriptionEcole> actives(Long eleveId) {
        return inscriptions.findByEleveIdOrderByIdDesc(eleveId).stream().filter(i -> "ACTIVE".equals(i.getStatut())).toList();
    }

    private Set<Long> classesDe(Eleve e) {
        return actives(e.getId()).stream().map(InscriptionEcole::getClasseId).collect(Collectors.toSet());
    }
}
