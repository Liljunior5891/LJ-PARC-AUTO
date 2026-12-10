package tg.parcauto.api.examen.passation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.personne.SessionEleve;
import tg.parcauto.api.examen.personne.SessionEleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.presence.SecuritePresence;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Connexion a l'espace eleve : code de l'etablissement, matricule et mot de
 * passe. Une session dure {@value #HEURES_SESSION} heures ; seule l'empreinte de
 * son jeton est gardee.
 * <p>
 * Toute une classe peut se connecter depuis la meme adresse (salle informatique
 * derriere un seul routeur) : la limite par adresse est donc large, la limite
 * par eleve (matricule) beaucoup plus stricte.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SessionEleveService {

    static final int HEURES_SESSION = 12;
    private static final int ECHECS_PAR_ELEVE = 8;
    private static final int ECHECS_PAR_ADRESSE = 200;
    private static final Duration FENETRE = Duration.ofMinutes(15);

    private final EleveRepository eleves;
    private final SessionEleveRepository sessions;
    private final StructureService structure;
    private final PasswordEncoder encodeur;
    private final LimiteurRequetes limiteur;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();

    public record Connexion(@NotBlank @Size(max = 30) String matricule, @NotBlank @Size(max = 72) String motDePasse) {
    }

    public record ChangementMotDePasse(@NotBlank String actuel, @NotBlank @Size(min = 6, max = 72) String nouveau) {
    }

    public record Profil(Long id, String matricule, String nomComplet, String classe, String etablissement,
                         String codeEtablissement, boolean motDePasseAChanger, boolean tiersTemps, boolean logo) {
    }

    public record Ouverture(String jeton, Instant expireLe, Profil eleve) {
    }

    public Ouverture connecter(Long etablissementId, Connexion c, String adresse, String appareil) {
        String cleEleve = "examen-eleve:" + etablissementId + ":" + c.matricule().trim().toUpperCase(Locale.ROOT);
        String cleAdresse = "examen-adresse:" + adresse;
        String trop = "Trop d'essais : patientez quelques minutes avant de reessayer";
        limiteur.verifier(cleEleve, ECHECS_PAR_ELEVE, FENETRE, trop);
        limiteur.verifier(cleAdresse, ECHECS_PAR_ADRESSE, FENETRE, trop);
        Eleve e = eleves.findByEtablissementIdAndMatriculeIgnoreCase(etablissementId, c.matricule().trim()).orElse(null);
        if (e == null || !e.isActif() || !encodeur.matches(c.motDePasse(), e.getMotDePasseHash())) {
            limiteur.noter(cleEleve);
            limiteur.noter(cleAdresse);
            throw new BusinessException("Matricule ou mot de passe incorrect");
        }
        limiteur.oublier(cleEleve);
        byte[] octets = new byte[32];
        hasard.nextBytes(octets);
        String jeton = HexFormat.of().formatHex(octets);
        SessionEleve s = new SessionEleve();
        s.setEleveId(e.getId());
        s.setJetonEmpreinte(SecuritePresence.sha256(jeton));
        s.setExpireLe(Instant.now().plus(Duration.ofHours(HEURES_SESSION)));
        s.setDerniereActivite(Instant.now());
        s.setAppareil(appareil == null ? null : appareil.substring(0, Math.min(255, appareil.length())));
        sessions.save(s);
        return new Ouverture(jeton, s.getExpireLe(), profil(e));
    }

    @Transactional(readOnly = true)
    public Profil profil(Long eleveId) {
        return profil(eleve(eleveId));
    }

    public Profil changerMotDePasse(Long eleveId, Long sessionId, ChangementMotDePasse r) {
        Eleve e = eleve(eleveId);
        if (!encodeur.matches(r.actuel(), e.getMotDePasseHash())) {
            throw new BusinessException("Le mot de passe actuel est incorrect");
        }
        if (r.actuel().equals(r.nouveau())) {
            throw new BusinessException("Choisissez un mot de passe different du precedent");
        }
        e.setMotDePasseHash(encodeur.encode(r.nouveau()));
        e.setMotDePasseAChanger(false);
        // Les autres sessions de l'eleve (autre appareil) sont fermees ; celle-ci reste ouverte.
        sessions.findByEleveId(eleveId).stream()
                .filter(s -> !s.getId().equals(sessionId))
                .forEach(sessions::delete);
        return profil(e);
    }

    public void deconnecter(Long sessionId) {
        sessions.deleteById(sessionId);
    }

    /** Sessions expirees : effacees chaque nuit (toutes entreprises). */
    @Scheduled(cron = "0 40 3 * * *")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public void purger() {
        jdbc.update("delete from exa_session_eleve where expire_le < now()");
    }

    private Profil profil(Eleve e) {
        Etablissement etab = structure.etablissement(e.getEtablissementId());
        Classe c = e.getClasseId() == null ? null : structure.classe(e.getClasseId());
        return new Profil(e.getId(), e.getMatricule(), e.nomComplet(), c == null ? null : c.getNom(), etab.getNom(),
                etab.getCodePublic(), e.isMotDePasseAChanger(), e.isTiersTemps(), etab.getLogoBase64() != null);
    }

    private Eleve eleve(Long id) {
        return eleves.findById(id).orElseThrow(ContexteEleveInterceptor.SessionEleveExpireeException::new);
    }
}
