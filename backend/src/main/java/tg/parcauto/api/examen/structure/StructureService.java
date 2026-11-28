package tg.parcauto.api.examen.structure;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.personne.EleveRepository;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Structure d'une institution : etablissements, annees scolaires et leurs
 * periodes, filieres, classes et matieres. Seul l'administrateur la modifie ;
 * les autres profils la lisent pour leurs ecrans.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructureService {

    /** Lettres et chiffres sans ambiguite a l'ecrit (ni O/0, ni I/1). */
    private static final String ALPHABET_CODE = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final EtablissementRepository etablissements;
    private final AnneeScolaireRepository annees;
    private final PeriodeRepository periodes;
    private final FiliereRepository filieres;
    private final ClasseRepository classes;
    private final MatiereRepository matieres;
    private final EleveRepository eleves;
    private final JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ vues et requetes

    public record EtablissementRequete(@NotBlank @Size(max = 120) String nom, @Size(max = 255) String adresse,
                                       @Size(max = 30) String telephone, Boolean actif) {
    }

    public record EtablissementVue(Long id, String nom, String codePublic, String adresse, String telephone,
                                   boolean actif) {
    }

    public record AnneeRequete(@NotNull Long etablissementId, @NotBlank @Size(max = 40) String libelle,
                               @NotNull LocalDate debut, @NotNull LocalDate fin, @NotNull Decoupage decoupage,
                               boolean courante) {
    }

    public record PeriodeVue(Long id, String libelle, int ordre, LocalDate debut, LocalDate fin) {
    }

    public record AnneeVue(Long id, Long etablissementId, String libelle, LocalDate debut, LocalDate fin,
                           Decoupage decoupage, boolean courante, List<PeriodeVue> periodes) {
    }

    public record PeriodeRequete(@NotBlank @Size(max = 40) String libelle, @NotNull LocalDate debut,
                                 @NotNull LocalDate fin) {
    }

    public record FiliereRequete(@NotNull Long etablissementId, @NotBlank @Size(max = 100) String nom) {
    }

    public record FiliereVue(Long id, Long etablissementId, String nom) {
    }

    public record ClasseRequete(@NotNull Long etablissementId, @NotNull Long anneeId, Long filiereId,
                                @NotBlank @Size(max = 80) String nom, @Size(max = 40) String niveau, Boolean actif) {
    }

    public record ClasseVue(Long id, Long etablissementId, Long anneeId, String annee, Long filiereId, String filiere,
                            String nom, String niveau, boolean actif, long eleves) {
    }

    public record MatiereRequete(@NotNull Long etablissementId, @NotBlank @Size(max = 100) String nom,
                                 @Size(max = 20) String code, @Positive BigDecimal coefficient, Boolean actif) {
    }

    public record MatiereVue(Long id, Long etablissementId, String nom, String code, BigDecimal coefficient,
                             boolean actif) {
    }

    /** Toute la structure d'un etablissement, en un appel, pour les listes deroulantes. */
    public record Structure(EtablissementVue etablissement, List<AnneeVue> annees, List<FiliereVue> filieres,
                            List<ClasseVue> classes, List<MatiereVue> matieres) {
    }

    // ================================================================ etablissements

    @Transactional(readOnly = true)
    public List<EtablissementVue> etablissements(PerimetreExamen.Perimetre pe) {
        return etablissements.findAllByOrderByNomAsc().stream()
                .filter(e -> pe.tout() || pe.etablissements().contains(e.getId()))
                .map(StructureService::vue).toList();
    }

    public EtablissementVue creerEtablissement(EtablissementRequete r) {
        if (etablissements.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Un etablissement porte deja ce nom");
        }
        Etablissement e = new Etablissement();
        e.setCodePublic(nouveauCode());
        remplir(e, r);
        return vue(etablissements.save(e));
    }

    public EtablissementVue modifierEtablissement(Long id, EtablissementRequete r) {
        Etablissement e = etablissement(id);
        remplir(e, r);
        return vue(e);
    }

    private void remplir(Etablissement e, EtablissementRequete r) {
        e.setNom(r.nom().trim());
        e.setAdresse(vide(r.adresse()));
        e.setTelephone(vide(r.telephone()));
        if (r.actif() != null) {
            e.setActif(r.actif());
        }
    }

    /** Code de connexion des eleves, unique sur toute la plateforme (lu hors cloisonnement). */
    private String nouveauCode() {
        for (int essai = 0; essai < 20; essai++) {
            StringBuilder code = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                code.append(ALPHABET_CODE.charAt(hasard.nextInt(ALPHABET_CODE.length())));
            }
            Integer pris = jdbc.queryForObject("select count(*) from exa_etablissement where code_public = ?",
                    Integer.class, code.toString());
            if (pris != null && pris == 0) {
                return code.toString();
            }
        }
        throw new IllegalStateException("Impossible de tirer un code d'etablissement libre");
    }

    public Etablissement etablissement(Long id) {
        return etablissements.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Etablissement", id));
    }

    // ================================================================ annees et periodes

    public AnneeVue creerAnnee(AnneeRequete r) {
        etablissement(r.etablissementId());
        verifierDates(r.debut(), r.fin());
        AnneeScolaire a = new AnneeScolaire();
        a.setEtablissementId(r.etablissementId());
        a.setLibelle(r.libelle().trim());
        a.setDebut(r.debut());
        a.setFin(r.fin());
        a.setDecoupage(r.decoupage());
        AnneeScolaire enregistree = annees.save(a);
        if (r.courante() || annees.findFirstByEtablissementIdAndCouranteTrue(r.etablissementId()).isEmpty()) {
            rendreCourante(enregistree);
        }
        // Periodes de meme longueur, ajustables ensuite une par une.
        long jours = ChronoUnit.DAYS.between(r.debut(), r.fin()) + 1;
        int n = r.decoupage().getPeriodes();
        LocalDate debut = r.debut();
        for (int i = 1; i <= n; i++) {
            LocalDate fin = i == n ? r.fin() : r.debut().plusDays(jours * i / n - 1);
            Periode p = new Periode();
            p.setAnneeId(enregistree.getId());
            p.setOrdre(i);
            p.setLibelle((i == 1 ? "1er " : i + "e ") + r.decoupage().getLibelle().toLowerCase());
            p.setDebut(debut);
            p.setFin(fin);
            periodes.save(p);
            debut = fin.plusDays(1);
        }
        return vue(enregistree);
    }

    public AnneeVue modifierAnnee(Long id, AnneeRequete r) {
        AnneeScolaire a = annee(id);
        verifierDates(r.debut(), r.fin());
        a.setLibelle(r.libelle().trim());
        a.setDebut(r.debut());
        a.setFin(r.fin());
        if (r.courante() && !a.isCourante()) {
            rendreCourante(a);
        }
        return vue(a);
    }

    private void rendreCourante(AnneeScolaire a) {
        annees.findFirstByEtablissementIdAndCouranteTrue(a.getEtablissementId())
                .filter(x -> !x.getId().equals(a.getId()))
                .ifPresent(x -> {
                    x.setCourante(false);
                    annees.saveAndFlush(x);
                });
        a.setCourante(true);
    }

    public PeriodeVue modifierPeriode(Long id, PeriodeRequete r) {
        Periode p = periodes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Periode", id));
        verifierDates(r.debut(), r.fin());
        p.setLibelle(r.libelle().trim());
        p.setDebut(r.debut());
        p.setFin(r.fin());
        return new PeriodeVue(p.getId(), p.getLibelle(), p.getOrdre(), p.getDebut(), p.getFin());
    }

    private static void verifierDates(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut)) {
            throw new BusinessException("La fin doit suivre le debut");
        }
    }

    public AnneeScolaire annee(Long id) {
        return annees.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Annee scolaire", id));
    }

    // ================================================================ filieres, classes, matieres

    public FiliereVue creerFiliere(FiliereRequete r) {
        etablissement(r.etablissementId());
        Filiere f = new Filiere();
        f.setEtablissementId(r.etablissementId());
        f.setNom(r.nom().trim());
        f = filieres.save(f);
        return new FiliereVue(f.getId(), f.getEtablissementId(), f.getNom());
    }

    public FiliereVue modifierFiliere(Long id, FiliereRequete r) {
        Filiere f = filieres.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Filiere", id));
        f.setNom(r.nom().trim());
        return new FiliereVue(f.getId(), f.getEtablissementId(), f.getNom());
    }

    public ClasseVue creerClasse(ClasseRequete r) {
        Classe c = new Classe();
        c.setEtablissementId(r.etablissementId());
        remplir(c, r);
        return vuesClasses(List.of(classes.save(c))).get(0);
    }

    public ClasseVue modifierClasse(Long id, ClasseRequete r) {
        Classe c = classe(id);
        remplir(c, r);
        return vuesClasses(List.of(c)).get(0);
    }

    private void remplir(Classe c, ClasseRequete r) {
        etablissement(r.etablissementId());
        if (!annee(r.anneeId()).getEtablissementId().equals(c.getEtablissementId())) {
            throw new BusinessException("Cette annee scolaire appartient a un autre etablissement");
        }
        if (r.filiereId() != null) {
            Filiere f = filieres.findById(r.filiereId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Filiere", r.filiereId()));
            if (!f.getEtablissementId().equals(c.getEtablissementId())) {
                throw new BusinessException("Cette filiere appartient a un autre etablissement");
            }
        }
        c.setAnneeId(r.anneeId());
        c.setFiliereId(r.filiereId());
        c.setNom(r.nom().trim());
        c.setNiveau(vide(r.niveau()));
        if (r.actif() != null) {
            c.setActif(r.actif());
        }
    }

    public Classe classe(Long id) {
        return classes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Classe", id));
    }

    public MatiereVue creerMatiere(MatiereRequete r) {
        etablissement(r.etablissementId());
        Matiere m = new Matiere();
        m.setEtablissementId(r.etablissementId());
        remplir(m, r);
        return vue(matieres.save(m));
    }

    public MatiereVue modifierMatiere(Long id, MatiereRequete r) {
        Matiere m = matiere(id);
        remplir(m, r);
        return vue(m);
    }

    private static void remplir(Matiere m, MatiereRequete r) {
        m.setNom(r.nom().trim());
        m.setCode(vide(r.code()));
        m.setCoefficient(r.coefficient() == null ? BigDecimal.ONE : r.coefficient());
        if (r.actif() != null) {
            m.setActif(r.actif());
        }
    }

    public Matiere matiere(Long id) {
        return matieres.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Matiere", id));
    }

    // ================================================================ lecture

    @Transactional(readOnly = true)
    public Structure structure(Long etablissementId) {
        Etablissement e = etablissement(etablissementId);
        List<AnneeScolaire> liste = annees.findByEtablissementIdOrderByDebutDesc(etablissementId);
        Map<Long, List<Periode>> parAnnee = periodes.findByAnneeIdInOrderByOrdreAsc(
                        liste.stream().map(AnneeScolaire::getId).toList())
                .stream().collect(Collectors.groupingBy(Periode::getAnneeId));
        return new Structure(vue(e),
                liste.stream().map(a -> vue(a, parAnnee.getOrDefault(a.getId(), List.of()))).toList(),
                filieres.findByEtablissementIdOrderByNomAsc(etablissementId).stream()
                        .map(f -> new FiliereVue(f.getId(), f.getEtablissementId(), f.getNom())).toList(),
                vuesClasses(classes.findByEtablissementIdOrderByNomAsc(etablissementId)),
                matieres.findByEtablissementIdOrderByNomAsc(etablissementId).stream().map(StructureService::vue).toList());
    }

    /** Noms des classes, pour les vues d'autres services. */
    @Transactional(readOnly = true)
    public Map<Long, Classe> classesParId(Collection<Long> ids) {
        return ids.isEmpty() ? Map.of() : classes.findByIdIn(ids).stream()
                .collect(Collectors.toMap(Classe::getId, Function.identity()));
    }

    @Transactional(readOnly = true)
    public Map<Long, Matiere> matieresParId(Collection<Long> ids) {
        return ids.isEmpty() ? Map.of() : matieres.findAllById(ids).stream()
                .collect(Collectors.toMap(Matiere::getId, Function.identity()));
    }

    private AnneeVue vue(AnneeScolaire a) {
        return vue(a, periodes.findByAnneeIdOrderByOrdreAsc(a.getId()));
    }

    private static AnneeVue vue(AnneeScolaire a, List<Periode> ps) {
        return new AnneeVue(a.getId(), a.getEtablissementId(), a.getLibelle(), a.getDebut(), a.getFin(),
                a.getDecoupage(), a.isCourante(),
                ps.stream().map(p -> new PeriodeVue(p.getId(), p.getLibelle(), p.getOrdre(), p.getDebut(), p.getFin()))
                        .toList());
    }

    private List<ClasseVue> vuesClasses(List<Classe> liste) {
        Map<Long, String> nomsAnnees = annees.findAllById(liste.stream().map(Classe::getAnneeId).distinct().toList())
                .stream().collect(Collectors.toMap(AnneeScolaire::getId, AnneeScolaire::getLibelle));
        Map<Long, String> nomsFilieres = filieres.findAllById(liste.stream().map(Classe::getFiliereId)
                        .filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Filiere::getId, Filiere::getNom));
        List<ClasseVue> vues = new ArrayList<>();
        for (Classe c : liste) {
            vues.add(new ClasseVue(c.getId(), c.getEtablissementId(), c.getAnneeId(), nomsAnnees.get(c.getAnneeId()),
                    c.getFiliereId(), c.getFiliereId() == null ? null : nomsFilieres.get(c.getFiliereId()),
                    c.getNom(), c.getNiveau(), c.isActif(), eleves.countByClasseIdAndActifTrue(c.getId())));
        }
        return vues;
    }

    private static EtablissementVue vue(Etablissement e) {
        return new EtablissementVue(e.getId(), e.getNom(), e.getCodePublic(), e.getAdresse(), e.getTelephone(),
                e.isActif());
    }

    private static MatiereVue vue(Matiere m) {
        return new MatiereVue(m.getId(), m.getEtablissementId(), m.getNom(), m.getCode(), m.getCoefficient(),
                m.isActif());
    }

    static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
