package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

/**
 * Qui fait quoi dans le module Ecole : l'administrateur tout ; le secretariat
 * les inscriptions, la scolarite et les absences ; le surveillant les absences
 * et la discipline ; le prof les notes, l'appel et les appreciations de ses
 * cours (affectations de Nova Examen).
 */
@Component
@RequiredArgsConstructor
public class AccesEcole {

    private final PerimetreExamen perimetre;

    public static boolean a(UtilisateurPrincipal p, Role role) {
        return PerimetreExamen.a(p, role);
    }

    /** Administration, secretariat ou surveillance : voit toutes les classes. */
    public boolean voitTout(UtilisateurPrincipal p) {
        return a(p, Role.ADMIN) || a(p, Role.SECRETARIAT_ECOLE) || a(p, Role.SURVEILLANT);
    }

    public void exigerAdmin(UtilisateurPrincipal p) {
        if (!a(p, Role.ADMIN)) {
            throw new AccessDeniedException("Reserve a l'administrateur de l'etablissement");
        }
    }

    /** Inscriptions et encaissements. */
    public void exigerScolarite(UtilisateurPrincipal p) {
        if (!a(p, Role.ADMIN) && !a(p, Role.SECRETARIAT_ECOLE)) {
            throw new AccessDeniedException("Reserve a l'administration et au secretariat");
        }
    }

    /** Absences justifiees, sanctions. */
    public void exigerVieScolaire(UtilisateurPrincipal p) {
        if (!voitTout(p)) {
            throw new AccessDeniedException("Reserve a l'administration, au secretariat et a la surveillance");
        }
    }

    /** Voir une classe : tout le personnel de direction, ou un prof qui y enseigne. */
    public void exigerClasse(UtilisateurPrincipal p, Long classeId) {
        if (voitTout(p)) {
            return;
        }
        if (!perimetre.de(p).classes().contains(classeId)) {
            throw new AccessDeniedException("Vous n'enseignez pas dans cette classe");
        }
    }

    /** Saisir les notes d'un cours : l'administrateur, ou le prof de ce cours. */
    public void exigerCours(UtilisateurPrincipal p, Long classeId, Long matiereId) {
        if (a(p, Role.ADMIN)) {
            return;
        }
        if (!perimetre.de(p).cours().contains(new PerimetreExamen.Cours(classeId, matiereId))) {
            throw new AccessDeniedException("Vous n'enseignez pas cette matiere dans cette classe");
        }
    }

    /** Fiche de prof de l'utilisateur, s'il en a une. */
    public Long profId(UtilisateurPrincipal p) {
        return perimetre.de(p).profId();
    }

    public java.util.Set<Long> classesDuProf(UtilisateurPrincipal p) {
        return perimetre.de(p).classes();
    }

    public java.util.Set<PerimetreExamen.Cours> coursDuProf(UtilisateurPrincipal p) {
        return perimetre.de(p).cours();
    }
}
