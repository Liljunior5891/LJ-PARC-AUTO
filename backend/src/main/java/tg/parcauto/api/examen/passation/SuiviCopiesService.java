package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Suivi des copies d'un examen : qui a commence, qui est sorti, qui a remis ;
 * journal d'incidents de chaque copie ; deblocage et temps ajoute.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SuiviCopiesService {

    private final CopieRepository copies;
    private final IncidentCopieRepository incidents;
    private final EleveRepository eleves;
    private final ExamenService fichesExamen;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final IncidentCopieService incidentsCopie;
    private final RemiseCopieService remises;
    private final PhotoCopieRepository photos;
    private final tg.parcauto.api.presence.SecuritePresence codesQr;
    private final tg.parcauto.api.parc.document.StockageFichierService stockage;

    public record LigneSuivi(Long eleveId, String matricule, String eleve, String classe, boolean tiersTemps,
                             Long copieId, String etat, Instant commenceeLe, Instant finPrevue, Instant remiseLe,
                             boolean remiseAuto, String motifRemise, boolean remiseTardive, int sorties,
                             long incidents, BigDecimal pointsAuto, boolean aCorriger, BigDecimal note,
                             Instant entreeSalleLe, Long dernierePhotoId, EtatCorrection etatCorrection) {
    }

    public record Suivi(Long examenId, String titre, String phase, int sortiesTolerees, Instant maintenant,
                        boolean entreeQr, boolean camera,
                        long attendus, long commences, long enCours, long verrouillees, long remises,
                        List<LigneSuivi> lignes) {
    }

    public record IncidentVue(Long id, String type, Instant survenuLe, String detail) {
    }

    /** Toutes les copies, et les eleves attendus qui n'ont pas commence. */
    @Transactional(readOnly = true)
    public Suivi suivi(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = visible(examenId, pe, utilisateurId);
        List<Eleve> attendus = eleves.findByClasseIdInAndActifTrue(x.getClasses());
        List<Copie> liste = copies.findByExamenId(examenId);
        Map<Long, Copie> parEleve = liste.stream().collect(Collectors.toMap(Copie::getEleveId, Function.identity()));
        Map<Long, Long> nbIncidents = liste.isEmpty() ? Map.of()
                : incidents.compterParCopie(liste.stream().map(Copie::getId).toList()).stream()
                .collect(Collectors.toMap(o -> (Long) o[0], o -> (Long) o[1]));
        Map<Long, Long> dernieres = liste.isEmpty() || !x.isCamera() ? Map.of()
                : photos.dernieres(liste.stream().map(Copie::getId).toList()).stream()
                .collect(Collectors.toMap(o -> (Long) o[0], o -> (Long) o[1]));
        // Un eleve change de classe apres avoir compose : sa copie reste listee.
        List<Long> horsClasse = parEleve.keySet().stream()
                .filter(id -> attendus.stream().noneMatch(e -> e.getId().equals(id))).toList();
        List<Eleve> tous = new ArrayList<>(attendus);
        tous.addAll(eleves.findAllById(horsClasse));
        Map<Long, Classe> classes = structure.classesParId(tous.stream().map(Eleve::getClasseId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        Instant maintenant = Instant.now();
        boolean fenetreFinie = maintenant.isAfter(x.getFin());
        // Correcteur aussi surveillant ou prof : il voit les noms, mais pas le numero des copies,
        // qu'il retrouverait dans la liste anonyme de correction.
        boolean masquer = anonymepour(x, pe);
        // Habilitations : les points et la note ne sont montres qu'a ceux qui peuvent corriger (pas au surveillant seul).
        boolean notes = perimetre.peutCorriger(pe, x, utilisateurId);
        List<LigneSuivi> lignes = tous.stream().map(e -> {
            Copie c = parEleve.get(e.getId());
            Classe cl = e.getClasseId() == null ? null : classes.get(e.getClasseId());
            String etat = c == null ? (fenetreFinie ? "ABSENT" : "PAS_COMMENCE")
                    : c.getStatut() == StatutCopie.EN_COURS && maintenant.isAfter(c.getFinPrevue()) ? "TEMPS_ECOULE"
                    : c.getStatut().name();
            return new LigneSuivi(e.getId(), e.getMatricule(), e.nomComplet(), cl == null ? null : cl.getNom(),
                    e.isTiersTemps(), c == null || masquer ? null : c.getId(), etat,
                    c == null ? null : c.getCommenceeLe(), c == null ? null : c.getFinPrevue(),
                    c == null ? null : c.getRemiseLe(), c != null && c.isRemiseAuto(), c == null ? null : c.getMotifRemise(),
                    c != null && c.isRemiseTardive(), c == null ? 0 : c.getSorties(),
                    c == null ? 0 : nbIncidents.getOrDefault(c.getId(), 0L),
                    c == null || !notes ? null : c.getPointsAuto(), c != null && c.isACorriger(),
                    c == null || !notes ? null : c.getNote(),
                    c == null ? null : c.getEntreeSalleLe(), c == null || masquer ? null : dernieres.get(c.getId()),
                    c == null ? null : c.getEtatCorrection());
        }).sorted(Comparator.comparing(LigneSuivi::eleve, String.CASE_INSENSITIVE_ORDER)).toList();
        return new Suivi(x.getId(), x.getTitre(), ExamenService.phase(x, maintenant), x.getSortiesTolerees(), maintenant,
                x.isEntreeQr(), x.isCamera(),
                attendus.size(), liste.size(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.EN_COURS).count(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.VERROUILLEE).count(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.REMISE).count(),
                lignes);
    }

    @Transactional(readOnly = true)
    public List<IncidentVue> incidents(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copie(copieId, pe, utilisateurId);
        return incidents.findByCopieIdOrderBySurvenuLeAsc(c.getId()).stream()
                .map(i -> new IncidentVue(i.getId(), i.getType(), i.getSurvenuLe(), i.getDetail())).toList();
    }

    /** Debloque une copie verrouillee ; une nouvelle sortie la rebloque. */
    public void debloquer(Long copieId, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() != StatutCopie.VERROUILLEE) {
            throw new BusinessException("Cette copie n'est pas bloquee");
        }
        c.setStatut(StatutCopie.EN_COURS);
        incidentsCopie.noterServeur(c, "DEBLOCAGE", "Debloquee par " + qui);
    }

    /** Temps supplementaire pour un eleve (incident technique, retard justifie). */
    public void ajouterTemps(Long copieId, int minutes, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        if (minutes < 1 || minutes > 240) {
            throw new BusinessException("Ajoutez de 1 a 240 minutes");
        }
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        Instant base = c.getFinPrevue().isBefore(Instant.now()) ? Instant.now() : c.getFinPrevue();
        c.setFinPrevue(base.plus(Duration.ofMinutes(minutes)));
        c.setMinutesAjoutees(c.getMinutesAjoutees() + minutes);
        incidentsCopie.noterServeur(c, "TEMPS_AJOUTE", minutes + " min ajoutees par " + qui);
    }

    /** Remet une copie a la place de l'eleve (il est parti, l'appareil est en panne). */
    public void remettre(Long copieId, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        remises.remettre(c, fichesExamen.examen(c.getExamenId()), true, "Remise par " + qui);
    }

    /**
     * Administrateur, surveillant, ou prof sur ses propres examens (le profil est
     * filtre par le controleur, l'examen par {@link #copie}) ; un correcteur seul n'agit pas.
     */
    private static void exigerSurveillance(PerimetreExamen.Perimetre pe) {
        if (!pe.admin() && pe.profId() == null && !pe.lecteur()) {
            throw new AccessDeniedException("Reserve aux surveillants");
        }
    }

    private Copie copie(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copies.findById(copieId).orElseThrow(() -> ResourceNotFoundException.of("Copie", copieId));
        Examen x = visible(c.getExamenId(), pe, utilisateurId);
        // Photos, incidents et actions d'une copie anonyme : pas pour qui la corrige.
        if (anonymepour(x, pe)) {
            throw new AccessDeniedException("Correction anonyme : la surveillance de cette copie est reservee aux autres surveillants");
        }
        return c;
    }

    /** L'examen est corrige anonymement et l'utilisateur est correcteur (hors administrateur). */
    private static boolean anonymepour(Examen x, PerimetreExamen.Perimetre pe) {
        return pe.correcteur() && !pe.admin() && x.isAnonymat() && !x.isNotesPubliees();
    }

    private Examen visible(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        if (!perimetre.voit(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        // Le suivi nomme les eleves : un correcteur seul n'y a pas acces tant que la correction est anonyme.
        boolean correcteurSeul = pe.correcteur() && !pe.admin() && !pe.surveillant() && pe.profId() == null;
        if (correcteurSeul && x.isAnonymat() && !x.isNotesPubliees()) {
            throw new AccessDeniedException("Correction anonyme : le suivi des eleves n'est pas ouvert aux correcteurs");
        }
        return x;
    }

    // ================================================================ entree en salle

    public record EntreeSalle(Long examenId, String titre, String code, String adresse, String svg,
                              int secondesRestantes) {
    }

    /**
     * Code de la salle, qui change toutes les 30 s : le surveillant l'affiche,
     * l'eleve le scanne (le QR ouvre son espace) ou le tape.
     */
    public EntreeSalle entree(Long examenId, String origine, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Examen x = visible(examenId, pe, utilisateurId);
        if (!x.isEntreeQr()) {
            throw new BusinessException("Cet examen ne demande pas de code de salle");
        }
        if (origine == null || !origine.matches("https?://[A-Za-z0-9.:-]{1,200}")) {
            throw new BusinessException("Adresse du site invalide");
        }
        if (x.getSecretQr() == null) {
            x.setSecretQr(codesQr.secretQr());
        }
        String code = codesQr.codeCourant(x.getSecretQr());
        String adresse = origine + "/eleve/entree/" + x.getId() + "/" + code;
        return new EntreeSalle(x.getId(), x.getTitre(), code, adresse,
                tg.parcauto.api.pointdevente.restauration.qr.CodeQr.svg(adresse),
                tg.parcauto.api.presence.SecuritePresence.secondesRestantes());
    }

    // ================================================================ photos de la camera

    public record PhotoVue(Long id, Instant priseLe) {
    }

    @Transactional(readOnly = true)
    public List<PhotoVue> photos(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Copie c = copie(copieId, pe, utilisateurId);
        return photos.findByCopieIdOrderByPriseLeAsc(c.getId()).stream()
                .map(p -> new PhotoVue(p.getId(), p.getPriseLe())).toList();
    }

    @Transactional(readOnly = true)
    public org.springframework.core.io.Resource photo(Long photoId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        PhotoCopie p = photos.findById(photoId).orElseThrow(() -> ResourceNotFoundException.of("Photo", photoId));
        copie(p.getCopieId(), pe, utilisateurId);
        return stockage.charger(p.getChemin());
    }
}
