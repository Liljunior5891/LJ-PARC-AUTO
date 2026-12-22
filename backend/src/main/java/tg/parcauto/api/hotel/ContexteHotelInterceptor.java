package tg.parcauto.api.hotel;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Pose l'entreprise d'une requete de la page de reservation, d'apres le code public de l'hotel. */
@Component
@RequiredArgsConstructor
public class ContexteHotelInterceptor implements HandlerInterceptor {

    private static final String POSE = ContexteHotelInterceptor.class.getName() + ".pose";
    private static final Pattern FORME_CODE = Pattern.compile("^[A-Za-z0-9]{4,12}$");

    private final JdbcTemplate jdbc;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
        @SuppressWarnings("unchecked")
        Map<String, String> variables = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String code = variables == null ? null : variables.get("code");
        if (code == null || !FORME_CODE.matcher(code).matches()) {
            throw new ResourceNotFoundException("Hotel introuvable");
        }
        List<Long> trouves = jdbc.queryForList(
                "select entreprise_id from htl_reglage where code_public = ? and reservation_en_ligne", Long.class,
                code.toUpperCase());
        if (trouves.isEmpty()) {
            throw new ResourceNotFoundException("Hotel introuvable ou reservation en ligne fermee");
        }
        ContexteEntreprise.definir(trouves.get(0));
        request.setAttribute(POSE, Boolean.TRUE);
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                @NonNull Object handler, Exception ex) {
        if (request.getAttribute(POSE) != null) {
            ContexteEntreprise.effacer();
        }
    }
}
