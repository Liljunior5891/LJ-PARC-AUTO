package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.SecuritePresence;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Espace parent : un compte par numero de telephone, celui saisi sur la fiche
 * des enfants. L'ecole cree le compte (mot de passe envoye par WhatsApp) ; le
 * parent voit ses enfants, leurs bulletins publies, absences, emploi du temps
 * et le reste a payer.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ParentService {

    static final int HEURES_SESSION = 24 * 7;
    private static final int ECHECS_PAR_COMPTE = 8;
    private static final int ECHECS_PAR_ADRESSE = 100;
    private static final Duration FENETRE = Duration.ofMinutes(15);
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    private final ParentEleveRepository parents;
    private final SessionParentRepository sessions;
    private final EleveRepository eleves;
    private final ClasseRepository classes;
    private final EtablissementRepository etablissements;
    private final PeriodeRepository periodes;
    private final PublicationBulletinRepository publications;
    private final InscriptionEcoleRepository inscriptions;
    private final ScolariteService scolarite;
    private final NotesService notes;
    private final VieScolaireService vieScolaire;
    private final EmploiDuTempsService edt;
    private final NotificationService notifications;
    private final PasswordEncoder encodeur;
    private final LimiteurRequetes limiteur;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();

    /** Chiffres seuls, sans l'indicatif du Togo : « +228 90 00 00 00 » et « 90000000 » sont le meme numero. */
    public static String normaliser(String telephone) {
        if (telephone == null) {
            return null;
        }
        String c = telephone.replaceAll("\\D", "");
        if (c.startsWith("00")) {
            c = c.substring(2);
        }
        if (c.startsWith("228") && c.length() == 11) {
            c = c.substring(3);
        }
        return c.isEmpty() ? null : c;
    }

    // ------------------------------------------------------------- comptes (ecole)

    public record CompteParent(String telephone, String nom, List<String> enfants, boolean compte, boolean actif,
                               boolean motDePasseAChanger) {
    }

    public record Acces(String telephone, String motDePasse, String codeEtablissement, boolean envoyeWhatsApp) {
    }

    /** Parents connus : les telephones des fiches eleves, avec ou sans compte ouvert. */
    @Transactional(readOnly = true)
    public List<CompteParent> comptes() {
        Map<String, List<Eleve>> parTel = new LinkedHashMap<>();
        eleves.findAll().stream().filter(Eleve::isActif)
                .forEach(e -> {
                    String t = normaliser(e.getTelephoneParent());
                    if (t != null) {
                        parTel.computeIfAbsent(t, k -> new ArrayList<>()).add(e);
                    }
                });
        Map<String, ParentEleve> ouverts = parents.findAll().stream().collect(Collectors.toMap(ParentEleve::getTelephone, p -> p));
        return parTel.entrySet().stream().map(x -> {
            ParentEleve p = ouverts.get(x.getKey());
            String nom = p != null && p.getNom() != null ? p.getNom()
                    : x.getValue().stream().map(Eleve::getNomParent).filter(Objects::nonNull).findFirst().orElse(null);
            return new CompteParent(x.getKey(), nom, x.getValue().stream().map(Eleve::nomComplet).sorted().toList(), p != null,
                    p != null && p.isActif(), p != null && p.isMotDePasseAChanger());
        }).sorted(Comparator.comparing(CompteParent::nom, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))).toList();
    }

    /** Ouvre le compte ou lui donne un nouveau mot de passe, envoye par WhatsApp au parent. */
    public Acces ouvrir(String telephone) {
        String t = normaliser(telephone);
        List<Eleve> enfants = enfantsDe(t);
        if (enfants.isEmpty()) {
            throw new BusinessException("Aucun eleve n'a ce numero de parent sur sa fiche");
        }
        ParentEleve p = parents.findByTelephone(t).orElseGet(ParentEleve::new);
        String mdp = motDePasse();
        p.setTelephone(t);
        if (p.getNom() == null) {
            p.setNom(enfants.stream().map(Eleve::getNomParent).filter(Objects::nonNull).findFirst().orElse(null));
        }
        p.setMotDePasseHash(encodeur.encode(mdp));
        p.setMotDePasseAChanger(true);
        p.setActif(true);
        p = parents.save(p);
        // Les sessions ouvertes avec l'ancien mot de passe sont fermees.
        sessions.findByParentId(p.getId()).forEach(sessions::delete);
        Etablissement etab = etablissements.findById(enfants.get(0).getEtablissementId()).orElseThrow();
        notifications.whatsapp(ContexteEntreprise.exiger(), t, "Espace parent de " + etab.getNom() + " : code etablissement "
                + etab.getCodePublic() + ", telephone " + t + ", mot de passe " + mdp + ". Changez-le a la premiere connexion.", "ECOLE_PARENT");
        return new Acces(t, mdp, etab.getCodePublic(), true);
    }

    public void desactiver(String telephone) {
        ParentEleve p = parents.findByTelephone(normaliser(telephone)).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
        p.setActif(false);
        sessions.findByParentId(p.getId()).forEach(sessions::delete);
    }

    private String motDePasse() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            b.append(ALPHABET.charAt(hasard.nextInt(ALPHABET.length())));
        }
        return b.toString();
    }

    // ------------------------------------------------------------- session

    public record Connexion(@NotBlank @Size(max = 30) String telephone, @NotBlank @Size(max = 72) String motDePasse) {
    }

    public record ChangementMotDePasse(@NotBlank String actuel, @NotBlank @Size(min = 6, max = 72) String nouveau) {
    }

    public record Profil(String telephone, String nom, boolean motDePasseAChanger, List<Enfant> enfants) {
    }

    public record Enfant(Long id, String matricule, String nom, String classe, Long classeId, String etablissement) {
    }

    public record Ouverture(String jeton, Instant expireLe, Profil parent) {
    }

    public Ouverture connecter(Connexion c, String adresse) {
        String t = normaliser(c.telephone());
        String cle = "ecole-parent:" + ContexteEntreprise.exiger() + ":" + t;
        String cleAdresse = "ecole-adresse:" + adresse;
        String trop = "Trop d'essais : patientez quelques minutes avant de reessayer";
        limiteur.verifier(cle, ECHECS_PAR_COMPTE, FENETRE, trop);
        limiteur.verifier(cleAdresse, ECHECS_PAR_ADRESSE, FENETRE, trop);
        ParentEleve p = t == null ? null : parents.findByTelephone(t).orElse(null);
        if (p == null || !p.isActif() || !encodeur.matches(c.motDePasse(), p.getMotDePasseHash())) {
            limiteur.noter(cle);
            limiteur.noter(cleAdresse);
            throw new BusinessException("Telephone ou mot de passe incorrect");
        }
        limiteur.oublier(cle);
        byte[] octets = new byte[32];
        hasard.nextBytes(octets);
        String jeton = HexFormat.of().formatHex(octets);
        SessionParent s = new SessionParent();
        s.setParentId(p.getId());
        s.setJetonEmpreinte(SecuritePresence.sha256(jeton));
        s.setExpireLe(Instant.now().plus(Duration.ofHours(HEURES_SESSION)));
        s.setDerniereActivite(Instant.now());
        sessions.save(s);
        return new Ouverture(jeton, s.getExpireLe(), profil(p.getId()));
    }

    @Transactional(readOnly = true)
    public Profil profil(Long parentId) {
        ParentEleve p = parent(parentId);
        Map<Long, String> nomsClasses = classes.findAll().stream().collect(Collectors.toMap(Classe::getId, Classe::getNom));
        Map<Long, String> nomsEtab = etablissements.findAll().stream().collect(Collectors.toMap(Etablissement::getId, Etablissement::getNom));
        List<Enfant> enfants = enfantsDe(p.getTelephone()).stream()
                .map(e -> new Enfant(e.getId(), e.getMatricule(), e.nomComplet(), e.getClasseId() == null ? null : nomsClasses.get(e.getClasseId()),
                        e.getClasseId(), nomsEtab.get(e.getEtablissementId())))
                .toList();
        return new Profil(p.getTelephone(), p.getNom(), p.isMotDePasseAChanger(), enfants);
    }

    public Profil changerMotDePasse(Long parentId, Long sessionId, ChangementMotDePasse r) {
        ParentEleve p = parent(parentId);
        if (!encodeur.matches(r.actuel(), p.getMotDePasseHash())) {
            throw new BusinessException("Le mot de passe actuel est incorrect");
        }
        if (r.actuel().equals(r.nouveau())) {
            throw new BusinessException("Choisissez un mot de passe different du precedent");
        }
        p.setMotDePasseHash(encodeur.encode(r.nouveau()));
        p.setMotDePasseAChanger(false);
        sessions.findByParentId(parentId).stream().filter(s -> !s.getId().equals(sessionId)).forEach(sessions::delete);
        return profil(parentId);
    }

    public void deconnecter(Long sessionId) {
        sessions.deleteById(sessionId);
    }

    @Scheduled(cron = "0 45 3 * * *")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void purger() {
        jdbc.update("delete from ecl_session_parent where expire_le < now()");
    }

    // ------------------------------------------------------------- ce que voit le parent

    public record Periodes(Long classeId, List<PeriodePubliee> publiees) {
    }

    public record PeriodePubliee(Long periodeId, String libelle) {
    }

    public record Suivi(Enfant enfant, ScolariteService.InscriptionVue scolarite, List<PeriodePubliee> bulletins,
                        List<VieScolaireService.AbsenceVue> absences, List<EmploiDuTempsService.CoursVue> emploiDuTemps) {
    }

    /** Tout ce que le parent voit d'un enfant (le sien uniquement). */
    @Transactional(readOnly = true)
    public Suivi suivi(Long parentId, Long eleveId) {
        Eleve e = enfant(parentId, eleveId);
        Enfant enf = profil(parentId).enfants().stream().filter(x -> x.id().equals(eleveId)).findFirst().orElseThrow();
        ScolariteService.InscriptionVue insc = inscriptions.findByEleveIdOrderByIdDesc(eleveId).stream()
                .filter(i -> "ACTIVE".equals(i.getStatut())).findFirst().map(i -> scolarite.inscription(i.getId())).orElse(null);
        List<PeriodePubliee> pub = List.of();
        List<EmploiDuTempsService.CoursVue> cours = List.of();
        if (e.getClasseId() != null) {
            Set<Long> publiees = publications.findByClasseIdIn(List.of(e.getClasseId())).stream()
                    .map(PublicationBulletin::getPeriodeId).collect(Collectors.toSet());
            Classe c = classes.findById(e.getClasseId()).orElseThrow();
            pub = c.getAnneeId() == null ? List.of() : periodes.findByAnneeIdOrderByOrdreAsc(c.getAnneeId()).stream()
                    .filter(p -> publiees.contains(p.getId())).map(p -> new PeriodePubliee(p.getId(), p.getLibelle())).toList();
            cours = edt.cours(e.getClasseId(), null, null);
        }
        List<VieScolaireService.AbsenceVue> abs = vieScolaire.absencesDe(eleveId).stream().limit(100).toList();
        return new Suivi(enf, insc, pub, abs, cours);
    }

    @Transactional(readOnly = true)
    public NotesService.Bulletin bulletin(Long parentId, Long eleveId, Long periodeId) {
        Eleve e = enfant(parentId, eleveId);
        if (e.getClasseId() == null || !publications.existsByClasseIdAndPeriodeId(e.getClasseId(), periodeId)) {
            throw new ResourceNotFoundException("Ce bulletin n'est pas encore publie");
        }
        return notes.bulletin(eleveId, e.getClasseId(), periodeId);
    }

    @Transactional(readOnly = true)
    public List<ScolariteService.PaiementVue> paiements(Long parentId, Long eleveId) {
        enfant(parentId, eleveId);
        return inscriptions.findByEleveIdOrderByIdDesc(eleveId).stream().filter(i -> "ACTIVE".equals(i.getStatut())).findFirst()
                .map(i -> scolarite.paiementsDe(i.getId())).orElse(List.of());
    }

    private Eleve enfant(Long parentId, Long eleveId) {
        ParentEleve p = parent(parentId);
        Eleve e = eleves.findById(eleveId).orElseThrow(() -> new ResourceNotFoundException("Enfant introuvable"));
        if (!e.isActif() || !p.getTelephone().equals(normaliser(e.getTelephoneParent()))) {
            throw new ResourceNotFoundException("Enfant introuvable");
        }
        return e;
    }

    private List<Eleve> enfantsDe(String telephone) {
        if (telephone == null) {
            return List.of();
        }
        return eleves.findAll().stream().filter(Eleve::isActif)
                .filter(e -> telephone.equals(normaliser(e.getTelephoneParent()))).toList();
    }

    private ParentEleve parent(Long id) {
        return parents.findById(id).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
    }
}
