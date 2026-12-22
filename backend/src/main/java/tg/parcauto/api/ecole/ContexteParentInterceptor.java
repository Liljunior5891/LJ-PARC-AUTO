package tg.parcauto.api.ecole;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.SecuritePresence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pose l'entreprise d'une requete de l'espace parent, lue en SQL direct : a la
 * connexion d'apres le code public de l'etablissement, ensuite d'apres le jeton
 * de session (en-tete {@value #EN_TETE}), dont seule l'empreinte est stockee.
 */
@Component
@RequiredArgsConstructor
public class ContexteParentInterceptor implements HandlerInterceptor {

    public static final String EN_TETE = "X-Jeton-Parent";
    public static final String PARENT = ContexteParentInterceptor.class.getName() + ".parent";
    public static final String SESSION = ContexteParentInterceptor.class.getName() + ".session";
    public static final String ETABLISSEMENT = ContexteParentInterceptor.class.getName() + ".etablissement";

    private static final Pattern FORME_CODE = Pattern.compile("^[A-Za-z0-9]{4,8}$");
    private static final Pattern FORME_JETON = Pattern.compile("^[a-f0-9]{64}$");

    private final JdbcTemplate jdbc;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
        if (request.getRequestURI().startsWith("/api/public/ecole/etablissements/")) {
            @SuppressWarnings("unchecked")
            Map<String, String> variables = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            String code = variables == null ? null : variables.get("code");
            if (code == null || !FORME_CODE.matcher(code).matches()) {
                throw new ResourceNotFoundException("Code d'etablissement inconnu");
            }
            List<long[]> trouves = jdbc.query("select id, entreprise_id from exa_etablissement where code_public = ? and actif",
                    (rs, i) -> new long[]{rs.getLong(1), rs.getLong(2)}, code.toUpperCase());
            if (trouves.isEmpty()) {
                throw new ResourceNotFoundException("Code d'etablissement inconnu : verifiez-le aupres de l'ecole");
            }
            ContexteEntreprise.definir(trouves.get(0)[1]);
            request.setAttribute(ETABLISSEMENT, trouves.get(0)[0]);
            return true;
        }
        String jeton = request.getHeader(EN_TETE);
        if (jeton == null || !FORME_JETON.matcher(jeton).matches()) {
            throw new SessionParentExpireeException();
        }
        List<Object[]> trouves = jdbc.query("""
                        select s.id, s.entreprise_id, s.parent_id, s.derniere_activite
                        from ecl_session_parent s join ecl_parent p on p.id = s.parent_id
                        where s.jeton_empreinte = ? and s.expire_le > now() and p.actif
                        """,
                (rs, i) -> new Object[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getTimestamp(4)},
                SecuritePresence.sha256(jeton));
        if (trouves.isEmpty()) {
            throw new SessionParentExpireeException();
        }
        Object[] s = trouves.get(0);
        ContexteEntreprise.definir((Long) s[1]);
        request.setAttribute(SESSION, s[0]);
        request.setAttribute(PARENT, s[2]);
        Timestamp derniere = (Timestamp) s[3];
        if (derniere == null || derniere.toInstant().isBefore(Instant.now().minusSeconds(60))) {
            jdbc.update("update ecl_session_parent set derniere_activite = now() where id = ?", s[0]);
        }
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                @NonNull Object handler, Exception ex) {
        if (request.getAttribute(PARENT) != null || request.getAttribute(ETABLISSEMENT) != null) {
            ContexteEntreprise.effacer();
        }
    }

    /** Session absente ou expiree : l'espace parent renvoie a la connexion (401). */
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public static class SessionParentExpireeException extends RuntimeException {
        public SessionParentExpireeException() {
            super("Votre session a expire : reconnectez-vous");
        }
    }
}
