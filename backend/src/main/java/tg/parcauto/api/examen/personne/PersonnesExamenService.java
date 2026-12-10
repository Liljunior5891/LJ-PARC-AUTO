package tg.parcauto.api.examen.personne;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.abonnement.AbonnementService;
import tg.parcauto.api.plateforme.abonnement.Ressource;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurDto;
import tg.parcauto.api.security.UtilisateurRepository;
import tg.parcauto.api.security.UtilisateurService;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Profs (compte utilisateur au profil PROF, domaine et cours) et eleves
 * (matricule, mot de passe de l'espace eleve, amenagement de temps).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PersonnesExamenService {

    private static final String ALPHABET_MOT_DE_PASSE = "abcdefghjkmnpqrstuvwxyz23456789";

    private final ProfRepository profs;
    private final AffectationProfRepository affectations;
    private final EleveRepository eleves;
    private final SessionEleveRepository sessions;
    private final UtilisateurRepository utilisateurs;
    private final UtilisateurService comptes;
    private final StructureService structure;
    private final AbonnementService abonnement;
    private final PasswordEncoder encodeur;
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ profs

    public record CoursRequete(@NotNull Long classeId, @NotNull Long matiereId) {
    }

    /** Nouveau compte (email, nom, mot de passe) ou compte existant ({@code utilisateurId}). */
    public record ProfCreation(Long utilisateurId,
                               @Email @Size(max = 150) String email,
                               @Size(max = 100) String nom,
                               @Size(max = 100) String prenom,
                               @Size(max = 30) String telephone,
                               @Size(max = 72) String motDePasse,
                               @Size(max = 120) String domaine,
                               List<@Valid CoursRequete> cours) {
    }

    public record ProfModification(@Size(max = 120) String domaine, Boolean actif, List<@Valid CoursRequete> cours) {
    }

    public record CoursVue(Long id, Long classeId, String classe, Long matiereId, String matiere, Long etablissementId) {
    }

    public record ProfVue(Long id, Long utilisateurId, String nomComplet, String email, String telephone,
                          String domaine, boolean actif, List<CoursVue> cours) {
    }

    public record CompteLibre(Long id, String nomComplet, String email) {
    }

    @Transactional(readOnly = true)
    public List<ProfVue> profs() {
        List<Prof> liste = profs.findAll();
        Map<Long, Utilisateur> parCompte = utilisateurs.findAllById(liste.stream().map(Prof::getUtilisateurId).toList())
                .stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        Map<Long, List<AffectationProf>> parProf = affectations.findByProfIdIn(liste.stream().map(Prof::getId).toList())
                .stream().collect(Collectors.groupingBy(AffectationProf::getProfId));
        List<AffectationProf> toutes = parProf.values().stream().flatMap(List::stream).toList();
        Map<Long, Classe> classes = structure.classesParId(toutes.stream().map(AffectationProf::getClasseId).collect(Collectors.toSet()));
        Map<Long, Matiere> matieres = structure.matieresParId(toutes.stream().map(AffectationProf::getMatiereId).collect(Collectors.toSet()));
        return liste.stream()
                .map(p -> vue(p, parCompte.get(p.getUtilisateurId()), parProf.getOrDefault(p.getId(), List.of()), classes, matieres))
                .sorted(java.util.Comparator.comparing(ProfVue::nomComplet, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Comptes au profil PROF qui n'ont pas encore de fiche. */
    @Transactional(readOnly = true)
    public List<CompteLibre> comptesSansFiche() {
        Long entreprise = ContexteEntreprise.exiger();
        Set<Long> dejaProfs = profs.findAll().stream().map(Prof::getUtilisateurId).collect(Collectors.toSet());
        return utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(entreprise).stream()
                .filter(Utilisateur::isActif)
                .filter(u -> u.getRoles().contains(Role.PROF) && !dejaProfs.contains(u.getId()))
                .map(u -> new CompteLibre(u.getId(), u.nomComplet(), u.getEmail()))
                .toList();
    }

    public ProfVue creerProf(ProfCreation r) {
        Long compteId;
        if (r.utilisateurId() != null) {
            Utilisateur u = utilisateurs.findByIdAndEntrepriseId(r.utilisateurId(), ContexteEntreprise.exiger())
                    .orElseThrow(() -> ResourceNotFoundException.of("Utilisateur", r.utilisateurId()));
            if (!u.getRoles().contains(Role.PROF)) {
                throw new BusinessException("Ajoutez d'abord le profil Professeur a ce compte (ecran Utilisateurs)");
            }
            compteId = u.getId();
        } else {
            if (vide(r.email()) || vide(r.nom()) || vide(r.motDePasse())) {
                throw new BusinessException("Email, nom et mot de passe provisoire sont obligatoires");
            }
            if (r.motDePasse().length() < UtilisateurDto.LONGUEUR_MOT_DE_PASSE) {
                throw new BusinessException("Le mot de passe compte au moins " + UtilisateurDto.LONGUEUR_MOT_DE_PASSE
                        + " caracteres");
            }
            compteId = comptes.creer(new UtilisateurDto.Creation(r.email().trim(), r.nom().trim(), r.prenom(),
                    r.telephone(), Set.of(Role.PROF), r.motDePasse())).id();
        }
        if (profs.existsByUtilisateurId(compteId)) {
            throw new BusinessException("Ce compte a deja une fiche de professeur");
        }
        Prof p = new Prof();
        p.setUtilisateurId(compteId);
        p.setDomaine(nettoyer(r.domaine()));
        p = profs.save(p);
        remplacerCours(p, r.cours());
        return prof(p.getId());
    }

    public ProfVue modifierProf(Long id, ProfModification r) {
        Prof p = profs.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Professeur", id));
        p.setDomaine(nettoyer(r.domaine()));
        if (r.actif() != null) {
            p.setActif(r.actif());
        }
        if (r.cours() != null) {
            remplacerCours(p, r.cours());
        }
        return prof(id);
    }

    private void remplacerCours(Prof p, List<CoursRequete> cours) {
        List<CoursRequete> voulus = cours == null ? List.of() : cours.stream().distinct().toList();
        Map<Long, Classe> classes = structure.classesParId(voulus.stream().map(CoursRequete::classeId).collect(Collectors.toSet()));
        Map<Long, Matiere> matieres = structure.matieresParId(voulus.stream().map(CoursRequete::matiereId).collect(Collectors.toSet()));
        for (CoursRequete c : voulus) {
            Classe classe = classes.get(c.classeId());
            Matiere matiere = matieres.get(c.matiereId());
            if (classe == null || matiere == null) {
                throw new BusinessException("Classe ou matiere introuvable");
            }
            if (!classe.getEtablissementId().equals(matiere.getEtablissementId())) {
                throw new BusinessException("La matiere " + matiere.getNom() + " n'appartient pas a l'etablissement de la classe "
                        + classe.getNom());
            }
        }
        List<AffectationProf> existantes = affectations.findByProfId(p.getId());
        Set<CoursRequete> deja = new HashSet<>();
        for (AffectationProf a : existantes) {
            CoursRequete c = new CoursRequete(a.getClasseId(), a.getMatiereId());
            if (voulus.contains(c)) {
                deja.add(c);
            } else {
                affectations.delete(a);
            }
        }
        for (CoursRequete c : voulus) {
            if (!deja.contains(c)) {
                AffectationProf a = new AffectationProf();
                a.setProfId(p.getId());
                a.setClasseId(c.classeId());
                a.setMatiereId(c.matiereId());
                affectations.save(a);
            }
        }
    }

    @Transactional(readOnly = true)
    public ProfVue prof(Long id) {
        return profs().stream().filter(v -> v.id().equals(id)).findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Professeur", id));
    }

    private static ProfVue vue(Prof p, Utilisateur u, List<AffectationProf> liste, Map<Long, Classe> classes,
                               Map<Long, Matiere> matieres) {
        List<CoursVue> cours = liste.stream().map(a -> {
            Classe c = classes.get(a.getClasseId());
            Matiere m = matieres.get(a.getMatiereId());
            return new CoursVue(a.getId(), a.getClasseId(), c == null ? "?" : c.getNom(), a.getMatiereId(),
                    m == null ? "?" : m.getNom(), c == null ? null : c.getEtablissementId());
        }).sorted(java.util.Comparator.comparing(CoursVue::classe).thenComparing(CoursVue::matiere)).toList();
        return new ProfVue(p.getId(), p.getUtilisateurId(), u == null ? "?" : u.nomComplet(), u == null ? null : u.getEmail(),
                u == null ? null : u.getTelephone(), p.getDomaine(), p.isActif() && (u == null || u.isActif()), cours);
    }

    // ================================================================ eleves

    public record EleveRequete(@NotNull Long etablissementId, Long classeId,
                               @Size(max = 30) @Pattern(regexp = "^[A-Za-z0-9._-]*$", message = "Matricule : lettres, chiffres, point, tiret") String matricule,
                               @NotBlank @Size(max = 80) String nom,
                               @Size(max = 80) String prenom,
                               @Pattern(regexp = "^[FM]?$") String sexe,
                               LocalDate dateNaissance,
                               @Size(max = 30) String telephone,
                               @Email @Size(max = 150) String email,
                               @Size(max = 120) String nomParent,
                               @Size(max = 30) String telephoneParent,
                               boolean tiersTemps,
                               Boolean actif) {
    }

    public record EleveVue(Long id, Long etablissementId, Long classeId, String classe, String matricule, String nom,
                           String prenom, String nomComplet, String sexe, LocalDate dateNaissance, String telephone,
                           String email, String nomParent, String telephoneParent, boolean tiersTemps, boolean actif,
                           boolean motDePasseAChanger) {
    }

    /** Le mot de passe n'est rendu qu'une fois, a la creation ou a la reinitialisation. */
    public record EleveAvecMotDePasse(EleveVue eleve, String motDePasse, String codeEtablissement) {
    }

    @Transactional(readOnly = true)
    public List<EleveVue> eleves(Long etablissementId, Long classeId, PerimetreExamen.Perimetre pe) {
        List<Eleve> liste = eleves.findByEtablissementIdOrderByNomAscPrenomAsc(etablissementId).stream()
                .filter(e -> classeId == null || classeId.equals(e.getClasseId()))
                .filter(e -> pe.admin() || (e.getClasseId() != null && pe.classes().contains(e.getClasseId())))
                .toList();
        Map<Long, Classe> classes = structure.classesParId(liste.stream().map(Eleve::getClasseId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        return liste.stream().map(e -> vue(e, classes.get(e.getClasseId()))).toList();
    }

    public EleveAvecMotDePasse creerEleve(EleveRequete r) {
        abonnement.verifierLimite(Ressource.ELEVES);
        String code = structure.etablissement(r.etablissementId()).getCodePublic();
        Eleve e = new Eleve();
        e.setEtablissementId(r.etablissementId());
        String matricule = vide(r.matricule()) ? nouveauMatricule(r.etablissementId()) : r.matricule().trim().toUpperCase();
        if (eleves.existsByEtablissementIdAndMatriculeIgnoreCase(r.etablissementId(), matricule)) {
            throw new BusinessException("Le matricule " + matricule + " est deja pris dans cet etablissement");
        }
        e.setMatricule(matricule);
        remplir(e, r);
        String motDePasse = nouveauMotDePasse();
        e.setMotDePasseHash(encodeur.encode(motDePasse));
        e.setMotDePasseAChanger(true);
        e = eleves.save(e);
        return new EleveAvecMotDePasse(vue(e, classeDe(e)), motDePasse, code);
    }

    public EleveVue modifierEleve(Long id, EleveRequete r) {
        Eleve e = eleve(id);
        boolean reactivation = !e.isActif() && Boolean.TRUE.equals(r.actif());
        if (reactivation) {
            abonnement.verifierLimite(Ressource.ELEVES);
        }
        remplir(e, r);
        if (!e.isActif()) {
            sessions.deleteByEleveId(e.getId());
        }
        return vue(e, classeDe(e));
    }

    public EleveAvecMotDePasse reinitialiserMotDePasse(Long id) {
        Eleve e = eleve(id);
        String motDePasse = nouveauMotDePasse();
        e.setMotDePasseHash(encodeur.encode(motDePasse));
        e.setMotDePasseAChanger(true);
        sessions.deleteByEleveId(e.getId());
        return new EleveAvecMotDePasse(vue(e, classeDe(e)), motDePasse,
                structure.etablissement(e.getEtablissementId()).getCodePublic());
    }

    private void remplir(Eleve e, EleveRequete r) {
        if (r.classeId() != null) {
            Classe c = structure.classe(r.classeId());
            if (!c.getEtablissementId().equals(e.getEtablissementId())) {
                throw new BusinessException("Cette classe appartient a un autre etablissement");
            }
        }
        e.setClasseId(r.classeId());
        e.setNom(r.nom().trim());
        e.setPrenom(nettoyer(r.prenom()));
        e.setSexe(vide(r.sexe()) ? null : r.sexe());
        e.setDateNaissance(r.dateNaissance());
        e.setTelephone(nettoyer(r.telephone()));
        e.setEmail(nettoyer(r.email()));
        e.setNomParent(nettoyer(r.nomParent()));
        e.setTelephoneParent(nettoyer(r.telephoneParent()));
        e.setTiersTemps(r.tiersTemps());
        if (r.actif() != null) {
            e.setActif(r.actif());
        }
    }

    public Eleve eleve(Long id) {
        return eleves.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Eleve", id));
    }

    /** Le prof ne touche qu'aux eleves de ses classes ; ici seul l'administrateur ecrit. */
    public void exigerVisible(Eleve e, PerimetreExamen.Perimetre pe) {
        if (!pe.tout() && (e.getClasseId() == null || !pe.classes().contains(e.getClasseId()))) {
            throw new AccessDeniedException("Cet eleve n'est pas dans vos classes");
        }
    }

    private Classe classeDe(Eleve e) {
        return e.getClasseId() == null ? null : structure.classe(e.getClasseId());
    }

    private static EleveVue vue(Eleve e, Classe c) {
        return new EleveVue(e.getId(), e.getEtablissementId(), e.getClasseId(), c == null ? null : c.getNom(),
                e.getMatricule(), e.getNom(), e.getPrenom(), e.nomComplet(), e.getSexe(), e.getDateNaissance(),
                e.getTelephone(), e.getEmail(), e.getNomParent(), e.getTelephoneParent(), e.isTiersTemps(), e.isActif(),
                e.isMotDePasseAChanger());
    }

    private String nouveauMatricule(Long etablissementId) {
        String annee = String.valueOf(LocalDate.now().getYear()).substring(2);
        for (int essai = 0; essai < 30; essai++) {
            String m = "E" + annee + String.format("%05d", hasard.nextInt(100_000));
            if (!eleves.existsByEtablissementIdAndMatriculeIgnoreCase(etablissementId, m)) {
                return m;
            }
        }
        throw new IllegalStateException("Impossible de tirer un matricule libre");
    }

    private String nouveauMotDePasse() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            s.append(ALPHABET_MOT_DE_PASSE.charAt(hasard.nextInt(ALPHABET_MOT_DE_PASSE.length())));
        }
        return s.toString();
    }

    private static boolean vide(String s) {
        return s == null || s.isBlank();
    }

    private static String nettoyer(String s) {
        return vide(s) ? null : s.trim();
    }
}
