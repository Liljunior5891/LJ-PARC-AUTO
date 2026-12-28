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
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.SecuritePresence;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Sessions de l'espace parent : connexion, changement de mot de passe, deconnexion.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ConnexionParentService {

    static final int HEURES_SESSION = 24 * 7;
    private static final int ECHECS_PAR_COMPTE = 8;
    private static final int ECHECS_PAR_ADRESSE = 100;
    private static final Duration FENETRE = Duration.ofMinutes(15);

    private final ParentEleveRepository parents;
    private final SessionParentRepository sessions;
    private final PasswordEncoder encodeur;
    private final LimiteurRequetes limiteur;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();
    private final EnfantsParentService enfantsParent;

    public record Connexion(@NotBlank @Size(max = 30) String telephone, @NotBlank @Size(max = 72) String motDePasse) {
    }

    public record ChangementMotDePasse(@NotBlank String actuel, @NotBlank @Size(min = 6, max = 72) String nouveau) {
    }

    public record Ouverture(String jeton, Instant expireLe, EnfantsParentService.Profil parent) {
    }

    public Ouverture connecter(Connexion c, String adresse) {
        String t = ParentEleve.normaliser(c.telephone());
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
        return new Ouverture(jeton, s.getExpireLe(), enfantsParent.profil(p.getId()));
    }

    public EnfantsParentService.Profil changerMotDePasse(Long parentId, Long sessionId, ChangementMotDePasse r) {
        ParentEleve p = enfantsParent.parent(parentId);
        if (!encodeur.matches(r.actuel(), p.getMotDePasseHash())) {
            throw new BusinessException("Le mot de passe actuel est incorrect");
        }
        if (r.actuel().equals(r.nouveau())) {
            throw new BusinessException("Choisissez un mot de passe different du precedent");
        }
        p.setMotDePasseHash(encodeur.encode(r.nouveau()));
        p.setMotDePasseAChanger(false);
        sessions.findByParentId(parentId).stream().filter(s -> !s.getId().equals(sessionId)).forEach(sessions::delete);
        return enfantsParent.profil(parentId);
    }

    public void deconnecter(Long sessionId) {
        sessions.deleteById(sessionId);
    }

    @Scheduled(cron = "0 45 3 * * *")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void purger() {
        jdbc.update("delete from ecl_session_parent where expire_le < now()");
    }
}
