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

import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.ImageSure;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Optional;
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
    private static final long TAILLE_LOGO_MAX = 512 * 1024;
    /** Plus grand cote du logo garde : assez net pour l'en-tete et le PDF, quelques dizaines de Ko. */
    private static final int COTE_LOGO = 256;
    private static final BigDecimal COEF_MAX = new BigDecimal("999.99");

    private final EtablissementRepository etablissements;
    private final AnneeScolaireRepository annees;
    private final PeriodeRepository periodes;
    private final FiliereRepository filieres;
    private final ClasseRepository classes;
    private final MatiereRepository matieres;
    private final EleveRepository eleves;
    private final CoefficientClasseRepository coefficientsClasse;
    private final JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ vues et requetes

    public record EtablissementRequete(@NotBlank @Size(max = 120) String nom, @Size(max = 255) String adresse,
                                       @Size(max = 30) String telephone, Boolean actif) {
    }

    public record EtablissementVue(Long id, String nom, String codePublic, String adresse, String telephone,
                                   boolean actif, boolean logo) {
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
                            String nom, String niveau, boolean actif, long eleves,
                            Map<Long, BigDecimal> coefficients) {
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

    public EtablissementVue remplacerLogo(Long id, MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Aucun fichier de logo n'a ete transmis");
        }
        if (fichier.getSize() > TAILLE_LOGO_MAX) {
            throw new BusinessException("Le logo ne doit pas depasser 512 Ko");
        }
        Etablissement e = etablissement(id);
        // Contenu verifie, reduit a 256 px et re-encode en PNG : un fichier malforme ou une grande photo
        // ne pese pas sur chaque connexion eleve ni sur les bulletins.
        try {
            e.setLogoBase64(Base64.getEncoder().encodeToString(
                    ImageSure.enPng(ImageSure.reduire(ImageSure.lire(fichier.getBytes(), "Logo"), COTE_LOGO))));
        } catch (IOException ex) {
            throw new BusinessException("Lecture du logo impossible");
        }
        return vue(e);
    }

    public EtablissementVue supprimerLogo(Long id) {
        Etablissement e = etablissement(id);
        e.setLogoBase64(null);
        return vue(e);
    }

    /** Octets PNG du logo, pour l'espace eleve et les PDF. */
    @Transactional(readOnly = true)
    public Optional<byte[]> logo(Long etablissementId) {
        return Optional.ofNullable(etablissement(etablissementId).getLogoBase64()).map(Base64.getDecoder()::decode);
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
        // Eleves deja inscrits pour cette annee (module Ecole) : ils passent dans leur nouvelle classe a son ouverture.
        jdbc.update("""
                update exa_eleve e set classe_id = i.classe_id from ecl_inscription i
                where i.eleve_id = e.id and i.annee_id = ? and i.statut = 'ACTIVE' and e.classe_id is distinct from i.classe_id
                """, a.getId());
    }

    public PeriodeVue modifierPeriode(Long id, PeriodeRequete r) {
        Periode p = periodes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Periode", id));
        verifierDates(r.debut(), r.fin());
        AnneeScolaire a = annee(p.getAnneeId());
        if (r.debut().isBefore(a.getDebut()) || r.fin().isAfter(a.getFin())) {
            throw new BusinessException("La periode doit rester dans l'annee scolaire (du " + a.getDebut()
                    + " au " + a.getFin() + ")");
        }
        for (Periode autre : periodes.findByAnneeIdOrderByOrdreAsc(p.getAnneeId())) {
            if (!autre.getId().equals(id) && !r.debut().isAfter(autre.getFin()) && !r.fin().isBefore(autre.getDebut())) {
                throw new BusinessException("Ces dates chevauchent « " + autre.getLibelle() + " » (du "
                        + autre.getDebut() + " au " + autre.getFin() + ")");
            }
        }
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

    /**
     * Remplace les coefficients propres a la classe : matiere -> coefficient.
     * Une matiere absente reprend le coefficient de l'etablissement.
     */
    public ClasseVue modifierCoefficients(Long classeId, Map<Long, BigDecimal> demandes) {
        Classe c = classe(classeId);
        Map<Long, Matiere> connues = matieresParId(demandes.keySet());
        demandes.forEach((matiereId, coef) -> {
            Matiere m = connues.get(matiereId);
            if (m == null || !m.getEtablissementId().equals(c.getEtablissementId())) {
                throw new BusinessException("Matiere inconnue dans cet etablissement");
            }
            if (coef == null || coef.signum() <= 0 || coef.compareTo(COEF_MAX) > 0) {
                throw new BusinessException("Le coefficient de " + m.getNom() + " doit etre entre 0,01 et 999,99");
            }
        });
        Map<Long, CoefficientClasse> actuels = coefficientsClasse.findByClasseId(classeId).stream()
                .collect(Collectors.toMap(CoefficientClasse::getMatiereId, Function.identity()));
        actuels.values().stream().filter(x -> !demandes.containsKey(x.getMatiereId())).forEach(coefficientsClasse::delete);
        demandes.forEach((matiereId, coef) -> {
            CoefficientClasse x = actuels.get(matiereId);
            if (x == null) {
                x = new CoefficientClasse();
                x.setClasseId(classeId);
                x.setMatiereId(matiereId);
            }
            x.setCoefficient(coef);
            coefficientsClasse.save(x);
        });
        coefficientsClasse.flush();
        return vuesClasses(List.of(c)).get(0);
    }

    /** Coefficients propres a la classe (matiere -> coefficient), sans ceux de l'etablissement. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> coefficientsDe(Long classeId) {
        return coefficientsClasse.findByClasseId(classeId).stream()
                .collect(Collectors.toMap(CoefficientClasse::getMatiereId, CoefficientClasse::getCoefficient));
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
                    c.getNom(), c.getNiveau(), c.isActif(), eleves.countByClasseIdAndActifTrue(c.getId()),
                    coefficientsDe(c.getId())));
        }
        return vues;
    }

    private static EtablissementVue vue(Etablissement e) {
        return new EtablissementVue(e.getId(), e.getNom(), e.getCodePublic(), e.getAdresse(), e.getTelephone(),
                e.isActif(), e.getLogoBase64() != null);
    }

    private static MatiereVue vue(Matiere m) {
        return new MatiereVue(m.getId(), m.getEtablissementId(), m.getNom(), m.getCode(), m.getCoefficient(),
                m.isActif());
    }

    static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
