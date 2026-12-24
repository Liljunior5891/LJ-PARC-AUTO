package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.personne.PersonnesExamenService;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.restauration.qr.CodeQr;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Badges a imprimer : eleves d'une classe, professeurs, et personnel (comptes de
 * l'ecole, plus les personnes sans compte saisies pour leur badge). Le code QR
 * porte le matricule ou le numero de la personne, sans autre donnee.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BadgesService {

    /** Une photo de 360 pixels pese environ 40 Ko ; la limite laisse de la marge. */
    private static final int PHOTO_MAX = 200_000;

    private final BadgeEcoleRepository badges;
    private final EleveRepository eleves;
    private final PersonnesExamenService personnes;
    private final UtilisateurRepository utilisateurs;
    private final StructureService structure;

    public enum Type { ELEVE, PROF, PERSONNEL }

    /** A qui appartient la photo : {@code COMPTE} pour un prof ou un membre du personnel qui se connecte. */
    public enum Porteur { ELEVE, COMPTE, SANS_COMPTE }

    public record Badge(Porteur porteur, Long id, String nom, String numero, String fonction, LocalDate dateNaissance,
                        String photo, String qr) {
    }

    /** Badges et ce qui est commun a tous : l'etablissement et son logo (PNG en base64). */
    public record Planche(String etablissement, String telephone, String logo, List<Badge> badges) {
    }

    public record Photo(@NotNull Porteur porteur, @NotNull Long id,
                        @Size(max = PHOTO_MAX, message = "photo trop lourde")
                        @Pattern(regexp = "^data:image/jpeg;base64,[A-Za-z0-9+/=]+$", message = "photo au format JPEG")
                        String photo) {
    }

    public record Personnel(@NotNull Long etablissementId, @NotBlank @Size(max = 150) String nom,
                            @NotBlank @Size(max = 80) String fonction) {
    }

    @Transactional(readOnly = true)
    public Planche planche(Long etablissementId, Type type, Long classeId) {
        Etablissement e = structure.etablissement(etablissementId);
        List<Badge> liste = switch (type) {
            case ELEVE -> eleves(etablissementId, classeId);
            case PROF -> profs(etablissementId);
            case PERSONNEL -> personnel(etablissementId);
        };
        return new Planche(e.getNom(), e.getTelephone(), e.getLogoBase64(), liste);
    }

    private List<Badge> eleves(Long etablissementId, Long classeId) {
        // Une classe a la fois : une ecole entiere ferait des dizaines de Mo de photos.
        if (classeId == null) {
            throw new BusinessException("Choisissez une classe");
        }
        String classe = structure.classesParId(Set.of(classeId)).values().stream().findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Classe", classeId)).getNom();
        List<Eleve> liste = eleves.findByEtablissementIdOrderByNomAscPrenomAsc(etablissementId).stream()
                .filter(x -> x.isActif() && classeId.equals(x.getClasseId())).toList();
        Map<Long, String> photos = photos(badges.findByEleveIdIn(liste.stream().map(Eleve::getId).toList()), BadgeEcole::getEleveId);
        // Nom de famille d'abord : si la place manque sur la carte, seuls les derniers prenoms sont coupes.
        return liste.stream().map(x -> badge(Porteur.ELEVE, x.getId(), (x.getNom() + " " + (x.getPrenom() == null ? "" : x.getPrenom())).trim(), x.getMatricule(), classe,
                x.getDateNaissance(), photos.get(x.getId()))).toList();
    }

    /** Professeurs qui enseignent dans l'etablissement, ou qui n'ont pas encore de cours. */
    private List<Badge> profs(Long etablissementId) {
        List<PersonnesExamenService.ProfVue> liste = personnes.profs().stream().filter(PersonnesExamenService.ProfVue::actif)
                .filter(p -> p.cours().isEmpty() || p.cours().stream().anyMatch(c -> etablissementId.equals(c.etablissementId())))
                .toList();
        Map<Long, String> photos = photosComptes(liste.stream().map(PersonnesExamenService.ProfVue::utilisateurId).toList());
        return liste.stream().map(p -> compte(p.utilisateurId(), p.nomComplet(),
                p.domaine() == null ? "Professeur" : "Professeur · " + p.domaine(), photos)).toList();
    }

    private List<Badge> personnel(Long etablissementId) {
        Set<Long> profs = personnes.profs().stream().map(PersonnesExamenService.ProfVue::utilisateurId).collect(Collectors.toSet());
        List<Utilisateur> comptes = utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.isActif() && !profs.contains(u.getId()) && fonction(u) != null).toList();
        Map<Long, String> photos = photosComptes(comptes.stream().map(Utilisateur::getId).toList());
        return java.util.stream.Stream.concat(
                comptes.stream().map(u -> compte(u.getId(), u.nomComplet(), fonction(u), photos)),
                badges.findByEtablissementIdAndActifTrueOrderByNomAsc(etablissementId).stream().map(BadgesService::sansCompte)).toList();
    }

    /** Fonction du compte dans l'ecole ; nulle pour un compte d'un autre module. */
    private static String fonction(Utilisateur u) {
        if (u.getRoles().contains(Role.SECRETARIAT_ECOLE)) {
            return "Secrétariat";
        }
        if (u.getRoles().contains(Role.SURVEILLANT)) {
            return "Surveillant";
        }
        return u.getRoles().contains(Role.ADMIN) ? "Administration" : null;
    }

    public void enregistrerPhoto(Photo r) {
        BadgeEcole b = switch (r.porteur()) {
            case ELEVE -> badges.findByEleveId(r.id()).orElseGet(() -> {
                BadgeEcole n = new BadgeEcole();
                n.setEleveId(eleves.findById(r.id()).orElseThrow(() -> ResourceNotFoundException.of("Eleve", r.id())).getId());
                return n;
            });
            case COMPTE -> badges.findByUtilisateurId(r.id()).orElseGet(() -> {
                BadgeEcole n = new BadgeEcole();
                n.setUtilisateurId(utilisateurs.findByIdAndEntrepriseId(r.id(), ContexteEntreprise.exiger())
                        .orElseThrow(() -> ResourceNotFoundException.of("Utilisateur", r.id())).getId());
                return n;
            });
            case SANS_COMPTE -> sansCompte(r.id());
        };
        b.setPhoto(r.photo());
        badges.save(b);
    }

    public Badge enregistrerPersonnel(Long id, Personnel r) {
        BadgeEcole b = id == null ? new BadgeEcole() : sansCompte(id);
        if (id == null) {
            b.setEtablissementId(structure.etablissement(r.etablissementId()).getId());
        }
        b.setNom(r.nom().trim());
        b.setFonction(r.fonction().trim());
        return sansCompte(badges.save(b));
    }

    /** Le numero du badge n'est jamais redonne : la fiche reste, retiree. */
    public void retirerPersonnel(Long id) {
        sansCompte(id).setActif(false);
    }

    private BadgeEcole sansCompte(Long id) {
        return badges.findById(id).filter(b -> b.getEtablissementId() != null && b.isActif())
                .orElseThrow(() -> ResourceNotFoundException.of("Personnel", id));
    }

    private static Badge sansCompte(BadgeEcole b) {
        return badge(Porteur.SANS_COMPTE, b.getId(), b.getNom(), String.format("PERS-%04d", b.getId()), b.getFonction(), null, b.getPhoto());
    }

    private static Badge compte(Long id, String nom, String fonction, Map<Long, String> photos) {
        return badge(Porteur.COMPTE, id, nom, String.format("EMP-%04d", id), fonction, null, photos.get(id));
    }

    private static Badge badge(Porteur porteur, Long id, String nom, String numero, String fonction, LocalDate naissance, String photo) {
        return new Badge(porteur, id, nom, numero, fonction, naissance, photo, CodeQr.svg(numero));
    }

    private Map<Long, String> photosComptes(Collection<Long> ids) {
        return photos(badges.findByUtilisateurIdIn(ids), BadgeEcole::getUtilisateurId);
    }

    private static Map<Long, String> photos(List<BadgeEcole> liste, Function<BadgeEcole, Long> cle) {
        return liste.stream().filter(b -> b.getPhoto() != null).collect(Collectors.toMap(cle, BadgeEcole::getPhoto));
    }
}
