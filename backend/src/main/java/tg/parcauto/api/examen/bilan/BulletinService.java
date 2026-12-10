package tg.parcauto.api.examen.bilan;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Bulletins de notes d'une classe pour une periode (ou toute l'annee).
 * <ul>
 *   <li>Seules comptent les notes publiees des devoirs et examens (ni
 *       entrainement ni concours).</li>
 *   <li>Chaque note est ramenee sur 20 ; la moyenne d'une matiere pondere les
 *       notes par le coefficient de chaque examen.</li>
 *   <li>La moyenne generale pondere les matieres par leur coefficient ; une
 *       matiere sans note n'y entre pas. Un eleve absent a un examen n'a pas de
 *       note pour cet examen (il n'est pas compte zero).</li>
 *   <li>Le rang suit la moyenne generale ; les ex aequo partagent le rang.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BulletinService {

    static final BigDecimal VINGT = BigDecimal.valueOf(20);

    private final ExamenRepository examens;
    private final CopieRepository copies;
    private final EleveRepository eleves;
    private final PeriodeRepository periodes;
    private final StructureService structure;

    public record MatiereBulletin(Long matiereId, String nom, BigDecimal coefficient) {
    }

    public record NoteMatiere(Long matiereId, BigDecimal moyenne, int notes, int examens) {
    }

    public record LigneBulletin(Long eleveId, String matricule, String nom, List<NoteMatiere> notes, BigDecimal moyenne,
                                Integer rang) {
    }

    public record StatMatiere(Long matiereId, BigDecimal moyenne, BigDecimal min, BigDecimal max) {
    }

    public record Bulletin(Long classeId, String classe, Long periodeId, String periode, String annee,
                           String etablissement, String adresseEtablissement, long examens,
                           List<MatiereBulletin> matieres, List<LigneBulletin> eleves, List<StatMatiere> stats,
                           BigDecimal moyenneClasse, BigDecimal moyenneMin, BigDecimal moyenneMax,
                           @com.fasterxml.jackson.annotation.JsonIgnore byte[] logo) {
    }

    public record PeriodeEleve(Long id, String libelle, boolean notes) {
    }

    /** L'administrateur voit toutes les classes ; le prof, celles ou il enseigne. */
    public void exigerClasse(PerimetreExamen.Perimetre pe, Long classeId) {
        if (!pe.admin() && !pe.classes().contains(classeId)) {
            throw new AccessDeniedException("Vous n'enseignez pas dans cette classe");
        }
    }

    public Bulletin bulletin(Long classeId, Long periodeId) {
        Classe classe = structure.classe(classeId);
        AnneeScolaire annee = structure.annee(classe.getAnneeId());
        Periode periode = null;
        if (periodeId != null) {
            periode = periodes.findById(periodeId).orElseThrow(() -> ResourceNotFoundException.of("Periode", periodeId));
            if (!periode.getAnneeId().equals(annee.getId())) {
                throw new BusinessException("Cette periode n'est pas dans l'annee de la classe");
            }
        }
        Etablissement etab = structure.etablissement(classe.getEtablissementId());
        final Long idPeriode = periodeId;
        List<Examen> retenus = examens.visiblesPourClasse(classeId).stream()
                .filter(Examen::isNotesPubliees)
                .filter(x -> x.getType() == TypeExamen.DEVOIR || x.getType() == TypeExamen.EXAMEN)
                .filter(x -> idPeriode == null || idPeriode.equals(x.getPeriodeId()))
                .toList();
        Map<Long, Matiere> matieres = structure.matieresParId(retenus.stream().map(Examen::getMatiereId)
                .collect(Collectors.toSet()));
        // Le coefficient propre a la classe l'emporte sur celui de l'etablissement.
        Map<Long, BigDecimal> coefsClasse = structure.coefficientsDe(classeId);
        List<MatiereBulletin> colonnes = matieres.values().stream()
                .sorted(Comparator.comparing(Matiere::getNom))
                .map(m -> new MatiereBulletin(m.getId(), m.getNom(),
                        coefsClasse.getOrDefault(m.getId(), m.getCoefficient()))).toList();

        List<Eleve> liste = eleves.findByClasseIdInAndActifTrue(List.of(classeId)).stream()
                .sorted(Comparator.comparing(Eleve::getNom).thenComparing(e -> Objects.toString(e.getPrenom(), "")))
                .toList();
        // Notes sur 20 par eleve, par examen.
        Map<Long, Map<Long, BigDecimal>> notes = new HashMap<>();
        for (Examen x : retenus) {
            for (Copie c : copies.findByExamenId(x.getId())) {
                if (c.getStatut() == StatutCopie.REMISE && c.getNote() != null) {
                    notes.computeIfAbsent(c.getEleveId(), k -> new HashMap<>())
                            .put(x.getId(), c.getNote().multiply(VINGT).divide(x.getNoteSur(), 4, RoundingMode.HALF_UP));
                }
            }
        }
        List<LigneBulletin> lignes = new ArrayList<>();
        for (Eleve e : liste) {
            Map<Long, BigDecimal> siennes = notes.getOrDefault(e.getId(), Map.of());
            List<NoteMatiere> parMatiere = new ArrayList<>();
            BigDecimal somme = BigDecimal.ZERO;
            BigDecimal coefs = BigDecimal.ZERO;
            for (MatiereBulletin m : colonnes) {
                BigDecimal s = BigDecimal.ZERO;
                BigDecimal k = BigDecimal.ZERO;
                int nb = 0;
                int total = 0;
                for (Examen x : retenus) {
                    if (!x.getMatiereId().equals(m.matiereId())) {
                        continue;
                    }
                    total++;
                    BigDecimal n = siennes.get(x.getId());
                    if (n != null) {
                        s = s.add(n.multiply(x.getCoefficient()));
                        k = k.add(x.getCoefficient());
                        nb++;
                    }
                }
                BigDecimal moy = k.signum() == 0 ? null : s.divide(k, 2, RoundingMode.HALF_UP);
                parMatiere.add(new NoteMatiere(m.matiereId(), moy, nb, total));
                if (moy != null) {
                    somme = somme.add(moy.multiply(m.coefficient()));
                    coefs = coefs.add(m.coefficient());
                }
            }
            lignes.add(new LigneBulletin(e.getId(), e.getMatricule(), e.nomComplet(), parMatiere,
                    coefs.signum() == 0 ? null : somme.divide(coefs, 2, RoundingMode.HALF_UP), null));
        }
        lignes = classer(lignes);

        List<StatMatiere> stats = new ArrayList<>();
        for (int i = 0; i < colonnes.size(); i++) {
            final int col = i;
            List<BigDecimal> moys = lignes.stream().map(l -> l.notes().get(col).moyenne()).filter(Objects::nonNull).toList();
            stats.add(new StatMatiere(colonnes.get(i).matiereId(), StatistiquesService.moyenne(moys),
                    moys.stream().min(BigDecimal::compareTo).orElse(null), moys.stream().max(BigDecimal::compareTo).orElse(null)));
        }
        List<BigDecimal> generales = lignes.stream().map(LigneBulletin::moyenne).filter(Objects::nonNull).toList();
        return new Bulletin(classe.getId(), classe.getNom(), periodeId, periode == null ? "Annee complete" : periode.getLibelle(),
                annee.getLibelle(), etab.getNom(), etab.getAdresse(), retenus.size(), colonnes, lignes, stats,
                StatistiquesService.moyenne(generales), generales.stream().min(BigDecimal::compareTo).orElse(null),
                generales.stream().max(BigDecimal::compareTo).orElse(null),
                etab.getLogoBase64() == null ? null : java.util.Base64.getDecoder().decode(etab.getLogoBase64()));
    }

    /** Rang par moyenne generale decroissante ; ex aequo au meme rang ; sans moyenne, pas de rang. */
    static List<LigneBulletin> classer(List<LigneBulletin> lignes) {
        List<BigDecimal> triees = lignes.stream().map(LigneBulletin::moyenne).filter(Objects::nonNull)
                .sorted(Comparator.reverseOrder()).toList();
        return lignes.stream().map(l -> new LigneBulletin(l.eleveId(), l.matricule(), l.nom(), l.notes(), l.moyenne(),
                l.moyenne() == null ? null : triees.indexOf(l.moyenne()) + 1)).toList();
    }

    /** Periodes de l'annee de la classe de l'eleve, avec un indicateur « des notes publiees existent ». */
    public List<PeriodeEleve> periodesEleve(Long eleveId) {
        Eleve e = eleves.findById(eleveId).orElseThrow();
        if (e.getClasseId() == null) {
            return List.of();
        }
        Classe classe = structure.classe(e.getClasseId());
        List<Examen> publies = examens.visiblesPourClasse(classe.getId()).stream().filter(Examen::isNotesPubliees)
                .filter(x -> x.getType() == TypeExamen.DEVOIR || x.getType() == TypeExamen.EXAMEN).toList();
        List<PeriodeEleve> liste = new ArrayList<>();
        for (Periode p : periodes.findByAnneeIdOrderByOrdreAsc(classe.getAnneeId())) {
            liste.add(new PeriodeEleve(p.getId(), p.getLibelle(), publies.stream().anyMatch(x -> p.getId().equals(x.getPeriodeId()))));
        }
        liste.add(new PeriodeEleve(null, "Annee complete", !publies.isEmpty()));
        return liste;
    }

    /** Bulletin de l'eleve connecte (sa classe, une periode de son annee). */
    public Bulletin bulletinEleve(Long eleveId, Long periodeId) {
        Eleve e = eleves.findById(eleveId).orElseThrow();
        if (e.getClasseId() == null) {
            throw new BusinessException("Vous n'etes inscrit dans aucune classe");
        }
        return bulletin(e.getClasseId(), periodeId);
    }

    /** Mention d'apres la moyenne sur 20 (echelle usuelle des bulletins et diplomes). */
    public static String appreciation(BigDecimal moyenne) {
        if (moyenne == null) {
            return "";
        }
        double m = moyenne.doubleValue();
        if (m >= 16) {
            return "Tres bien";
        }
        if (m >= 14) {
            return "Bien";
        }
        if (m >= 12) {
            return "Assez bien";
        }
        if (m >= 10) {
            return "Passable";
        }
        if (m >= 8) {
            return "Insuffisant";
        }
        return "Faible";
    }
}
