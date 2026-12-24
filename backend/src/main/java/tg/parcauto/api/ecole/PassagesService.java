package tg.parcauto.api.ecole;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Fin d'annee : l'annee suivante reprend les classes et les frais, puis chaque
 * classe passe en une fois (decisions, reinscriptions des admis et des redoublants).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PassagesService {

    private final StructureService structure;
    private final ClasseRepository classes;
    private final PeriodeRepository periodes;
    private final FraisScolariteRepository frais;
    private final UniteEnseignementRepository ues;
    private final InscriptionEcoleRepository inscriptions;
    private final ScolariteService scolarite;
    private final NotesService notes;
    private final ReglagesEcoleService reglages;

    // ------------------------------------------------------------- annee suivante

    public record AnneeSuivante(@NotNull Long anneeId, @NotBlank @Size(max = 40) String libelle, @NotNull LocalDate debut, @NotNull LocalDate fin,
                                boolean copierFrais) {
    }

    /** Cree l'annee avec les memes classes (coefficients, UE) et, au choix, les memes frais aux dates decalees. */
    public StructureService.AnneeVue preparer(AnneeSuivante r) {
        AnneeScolaire source = structure.annee(r.anneeId());
        if (!r.debut().isAfter(source.getDebut())) {
            throw new BusinessException("La nouvelle annee doit commencer apres celle qui se termine");
        }
        StructureService.AnneeVue nouvelle = structure.creerAnnee(new StructureService.AnneeRequete(source.getEtablissementId(), r.libelle(),
                r.debut(), r.fin(), source.getDecoupage(), false));
        Map<Long, Long> copies = new HashMap<>();
        for (Classe c : classes.findByEtablissementIdOrderByNomAsc(source.getEtablissementId())) {
            if (!c.isActif() || !source.getId().equals(c.getAnneeId())) {
                continue;
            }
            Long copie = structure.creerClasse(new StructureService.ClasseRequete(source.getEtablissementId(), nouvelle.id(), c.getFiliereId(),
                    c.getNom(), c.getNiveau(), true)).id();
            copies.put(c.getId(), copie);
            Map<Long, BigDecimal> coefficients = structure.coefficientsDe(c.getId());
            if (!coefficients.isEmpty()) {
                structure.modifierCoefficients(copie, coefficients);
            }
            for (UniteEnseignement u : ues.findByClasseIdOrderByPeriodeOrdreAscCodeAsc(c.getId())) {
                notes.enregistrerUe(null, new NotesService.UeRequete(copie, u.getPeriodeOrdre(), u.getCode(), u.getNom(), u.getCredits(),
                        new ArrayList<>(u.getMatiereIds())));
            }
        }
        if (r.copierFrais()) {
            long decalage = ChronoUnit.MONTHS.between(source.getDebut().withDayOfMonth(1), r.debut().withDayOfMonth(1));
            for (FraisScolarite f : frais.findByAnneeIdOrderByOrdreAscIdAsc(source.getId())) {
                if (!f.isActif() || (f.getClasseId() != null && !copies.containsKey(f.getClasseId()))) {
                    continue;
                }
                scolarite.enregistrerFrais(null, new ScolariteService.FraisRequete(nouvelle.id(), copies.get(f.getClasseId()), f.getLibelle(),
                        f.getMontant(), f.getEcheance() == null ? null : f.getEcheance().plusMonths(decalage), f.isNouveauxSeulement(),
                        f.getOrdre(), true));
            }
        }
        return nouvelle;
    }

    // ------------------------------------------------------------- passage d'une classe

    /** {@code propose} : la decision du conseil si elle est prise, sinon celle que la moyenne ou les credits suggerent. */
    public record Ligne(Long eleveId, String matricule, String eleve, BigDecimal moyenne, String decision, String propose, BigDecimal reste,
                        String prochaineClasse) {
    }

    public record Destination(Long classeId, String classe, Long anneeId, String annee) {
    }

    public record Passage(Long classeId, String classe, BigDecimal seuil, List<Destination> destinations, List<Ligne> lignes) {
    }

    @Transactional(readOnly = true)
    public Passage passage(Long classeId) {
        Classe c = structure.classe(classeId);
        AnneeScolaire annee = structure.annee(c.getAnneeId());
        List<Destination> destinations = destinations(annee);
        Map<Long, Destination> parClasse = destinations.stream().collect(Collectors.toMap(Destination::classeId, Function.identity()));
        List<InscriptionEcole> liste = inscriptions.findByClasseIdAndStatut(classeId, "ACTIVE");
        Map<Long, ScolariteService.InscriptionVue> vues = scolarite.vues(liste).stream()
                .collect(Collectors.toMap(ScolariteService.InscriptionVue::eleveId, Function.identity(), (a, b) -> a));
        Map<Long, String> suites = new HashMap<>();
        for (InscriptionEcole i : inscriptions.findByEleveIdInAndStatut(vues.keySet(), "ACTIVE")) {
            if (parClasse.containsKey(i.getClasseId())) {
                Destination d = parClasse.get(i.getClasseId());
                suites.put(i.getEleveId(), d.classe() + " (" + d.annee() + ")");
            }
        }
        List<Periode> toutes = periodes.findByAnneeIdOrderByOrdreAsc(annee.getId());
        BigDecimal seuil = reglages.reglage().getSeuilPassage();
        List<Ligne> lignes = toutes.isEmpty() ? List.of() : notes.synthese(classeId, toutes.get(toutes.size() - 1).getId()).bulletins().stream()
                .map(b -> {
                    BigDecimal m = b.moyenneAnnuelle() != null ? b.moyenneAnnuelle() : b.moyenne();
                    String suggere = b.semestre() != null ? (b.semestre().valide() ? "ADMIS" : "REDOUBLE")
                            : m == null ? null : m.compareTo(seuil) >= 0 ? "ADMIS" : "REDOUBLE";
                    return new Ligne(b.eleveId(), b.matricule(), b.eleve(), m, b.decision(), b.decision() != null ? b.decision() : suggere,
                            vues.get(b.eleveId()).situation().reste(), suites.get(b.eleveId()));
                }).toList();
        return new Passage(classeId, c.getNom(), seuil, destinations, lignes);
    }

    /** Classes ouvertes des annees qui suivent. */
    private List<Destination> destinations(AnneeScolaire annee) {
        Map<Long, AnneeScolaire> suivantes = new HashMap<>();
        List<Destination> l = new ArrayList<>();
        for (Classe c : classes.findByEtablissementIdOrderByNomAsc(annee.getEtablissementId())) {
            if (!c.isActif() || c.getAnneeId() == null) {
                continue;
            }
            AnneeScolaire a = suivantes.computeIfAbsent(c.getAnneeId(), structure::annee);
            if (a.getDebut().isAfter(annee.getDebut())) {
                l.add(new Destination(c.getId(), c.getNom(), a.getId(), a.getLibelle()));
            }
        }
        return l;
    }

    public record Decision(@NotNull Long eleveId, @NotNull @Pattern(regexp = "^(ADMIS|REDOUBLE|EXCLU)$") String decision, Long classeId) {
    }

    public record Demande(@NotNull Long classeId, @NotEmpty List<@Valid Decision> lignes) {
    }

    public record Resultat(int reinscrits, int dejaInscrits, int sansSuite) {
    }

    /** Enregistre les decisions et reinscrit chaque eleve dans la classe choisie ; un eleve deja reinscrit n'est pas touche. */
    public Resultat appliquer(Demande r) {
        AnneeScolaire annee = structure.annee(structure.classe(r.classeId()).getAnneeId());
        Map<Long, Destination> permises = destinations(annee).stream().collect(Collectors.toMap(Destination::classeId, Function.identity()));
        notes.decider(r.classeId(), r.lignes().stream().map(d -> new NotesService.Decision(d.eleveId(), d.decision())).toList());
        int faits = 0;
        int deja = 0;
        int sans = 0;
        for (Decision d : r.lignes()) {
            if ("EXCLU".equals(d.decision()) || d.classeId() == null) {
                sans++;
                continue;
            }
            Destination cible = permises.get(d.classeId());
            if (cible == null) {
                throw new BusinessException("Choisissez une classe ouverte de l'annee suivante");
            }
            if (inscriptions.findFirstByEleveIdAndAnneeIdAndStatutNot(d.eleveId(), cible.anneeId(), "ANNULEE").isPresent()) {
                deja++;
                continue;
            }
            scolarite.inscrire(new ScolariteService.InscriptionRequete(d.eleveId(), null, d.classeId(), null, "REDOUBLE".equals(d.decision()),
                    BigDecimal.ZERO, null));
            faits++;
        }
        return new Resultat(faits, deja, sans);
    }
}
