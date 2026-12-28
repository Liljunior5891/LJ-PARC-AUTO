package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Employes et lieux qu'un responsable peut voir ; l'administrateur voit tout.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PerimetrePresenceService {

    private final LieuPresenceRepository lieux;

    /**
     * Lieux que le compte suit : nul pour l'administrateur et le gerant, qui
     * voient tout ; sinon les lieux dont il est responsable.
     */
    @Transactional(readOnly = true)
    public Set<Long> perimetre(UtilisateurPrincipal p) {
        if (aRole(p, Role.ADMIN) || aRole(p, Role.GERANT)) {
            return null;
        }
        return lieux.findAll().stream().filter(l -> l.getResponsableIds().contains(p.getId()))
                .map(LieuPresence::getId).collect(Collectors.toSet());
    }

    static boolean visible(EmployePresence e, Set<Long> perimetre) {
        return perimetre == null || e.getLieux().stream().anyMatch(l -> perimetre.contains(l.getId()));
    }

    void exigerVisible(EmployePresence e, Set<Long> perimetre) {
        if (!visible(e, perimetre)) {
            throw new BusinessException("Cet employe n'est rattache a aucun de vos lieux");
        }
    }

    static boolean aRole(UtilisateurPrincipal p, Role role) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role.authority()));
    }
}
