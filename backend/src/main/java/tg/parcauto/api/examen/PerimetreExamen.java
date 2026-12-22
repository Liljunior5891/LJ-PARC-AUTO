package tg.parcauto.api.examen;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.personne.AffectationProf;
import tg.parcauto.api.examen.personne.AffectationProfRepository;
import tg.parcauto.api.examen.personne.Prof;
import tg.parcauto.api.examen.personne.ProfRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ce que chaque profil voit dans Nova Examen :
 * <ul>
 *   <li>l'administrateur : tout ;</li>
 *   <li>le surveillant et le correcteur : tous les examens publies, en lecture ;</li>
 *   <li>le prof : ses cours (matiere dans une classe), les eleves de ses classes,
 *       les examens qu'il a crees ou qui portent sur ses cours.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class PerimetreExamen {

    private final ProfRepository profs;
    private final AffectationProfRepository affectations;
    private final ClasseRepository classes;

    /** Cours confies au prof : couples classe / matiere. */
    public record Cours(Long classeId, Long matiereId) {
    }

    public record Perimetre(boolean admin, boolean lecteur, boolean correcteur, boolean surveillant, Long profId, Set<Cours> cours,
                            Set<Long> classes, Set<Long> etablissements) {

        /** Voit toute l'entreprise (administrateur, surveillant, correcteur). */
        public boolean tout() {
            return admin || lecteur;
        }
    }

    public Perimetre de(UtilisateurPrincipal p) {
        boolean admin = a(p, Role.ADMIN);
        // Secretariat du module Ecole : lit la structure partagee ; les ecrans d'Examen lui restent fermes (profil absent du module).
        boolean lecteur = a(p, Role.SURVEILLANT) || a(p, Role.CORRECTEUR) || a(p, Role.SECRETARIAT_ECOLE);
        Prof prof = a(p, Role.PROF) ? profs.findByUtilisateurId(p.getId()).filter(Prof::isActif).orElse(null) : null;
        boolean correcteur = a(p, Role.CORRECTEUR);
        boolean surveillant = a(p, Role.SURVEILLANT);
        if (prof == null) {
            return new Perimetre(admin, lecteur, correcteur, surveillant, null, Set.of(), Set.of(), Set.of());
        }
        List<AffectationProf> liste = affectations.findByProfId(prof.getId());
        Set<Cours> cours = liste.stream().map(x -> new Cours(x.getClasseId(), x.getMatiereId())).collect(Collectors.toSet());
        Set<Long> classesProf = cours.stream().map(Cours::classeId).collect(Collectors.toSet());
        Set<Long> etablissements = classes.findByIdIn(classesProf).stream().map(Classe::getEtablissementId)
                .collect(Collectors.toSet());
        return new Perimetre(admin, lecteur, correcteur, surveillant, prof.getId(), cours, classesProf, etablissements);
    }

    public void exigerAdmin(UtilisateurPrincipal p) {
        if (!a(p, Role.ADMIN)) {
            throw new AccessDeniedException("Reserve a l'administrateur de l'institution");
        }
    }

    /** Peut voir l'examen et ses copies. */
    public boolean voit(Perimetre pe, Examen e, Long utilisateurId) {
        return pe.tout() || estAuteurOuEnseignant(pe, e, utilisateurId);
    }

    /** Peut modifier l'examen : l'administrateur, ou le prof qui l'a cree ou qui enseigne la matiere a ces classes. */
    public void exigerEcriture(Perimetre pe, Examen e, Long utilisateurId) {
        if (!pe.admin() && !estAuteurOuEnseignant(pe, e, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
    }

    /** Le prof enseigne la matiere dans chacune des classes. */
    public void exigerCours(Perimetre pe, Long matiereId, Set<Long> classesExamen) {
        if (pe.admin()) {
            return;
        }
        // Concours ouvert au public, sans classe : le prof doit enseigner cette matiere quelque part.
        if (classesExamen.isEmpty() && pe.cours().stream().noneMatch(c -> c.matiereId().equals(matiereId))) {
            throw new AccessDeniedException("Vous n'enseignez pas cette matiere : seul l'administrateur peut ouvrir ce concours");
        }
        for (Long c : classesExamen) {
            if (!pe.cours().contains(new Cours(c, matiereId))) {
                throw new AccessDeniedException("Vous n'enseignez pas cette matiere dans toutes les classes choisies");
            }
        }
    }


    /**
     * Peut corriger les copies de l'examen : l'administrateur, tout correcteur,
     * et le prof qui a cree l'examen ou qui en enseigne la matiere.
     */
    public boolean peutCorriger(Perimetre pe, Examen e, Long utilisateurId) {
        return pe.admin() || pe.correcteur() || estAuteurOuEnseignant(pe, e, utilisateurId);
    }

    /** Tranche les arbitrages et publie les notes : l'administrateur, ou le prof de l'examen. */
    public boolean arbitre(Perimetre pe, Examen e, Long utilisateurId) {
        return pe.admin() || estAuteurOuEnseignant(pe, e, utilisateurId);
    }

    /** Le prof a cree l'examen ou en enseigne la matiere dans ses classes (sans les droits d'admin, surveillant, correcteur). */
    public boolean enseigne(Perimetre pe, Examen e, Long utilisateurId) {
        return estAuteurOuEnseignant(pe, e, utilisateurId);
    }

    private static boolean estAuteurOuEnseignant(Perimetre pe, Examen e, Long utilisateurId) {
        if (pe.profId() == null) {
            return false;
        }
        if (utilisateurId != null && utilisateurId.equals(e.getAuteurId())) {
            return true;
        }
        return !e.getClasses().isEmpty()
                && e.getClasses().stream().allMatch(c -> pe.cours().contains(new Cours(c, e.getMatiereId())));
    }

    public static boolean a(UtilisateurPrincipal p, Role role) {
        return p != null && p.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(role.authority()));
    }
}
