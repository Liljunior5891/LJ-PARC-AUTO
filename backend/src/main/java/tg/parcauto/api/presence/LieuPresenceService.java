package tg.parcauto.api.presence;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Lieux de pointage, leur position et leur code QR.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LieuPresenceService {

    private final EmployePresenceRepository employes;
    private final LieuPresenceRepository lieux;
    private final BornePresenceRepository bornes;
    private final UtilisateurRepository utilisateurs;
    private final SecuritePresence securite;
    private final PerimetrePresenceService perimetrePresence;

    /** Comptes qui peuvent etre responsables d'un lieu : gestionnaires de parc et superviseurs d'agence. */
    @Transactional(readOnly = true)
    public List<EmployePresenceService.CompteConvertible> responsablesPossibles() {
        return utilisateurs.findAll().stream()
                .filter(u -> ContexteEntreprise.exiger().equals(u.getEntrepriseId()) && u.isActif())
                .filter(u -> u.getRoles().contains(Role.GESTIONNAIRE_PARC) || u.getRoles().contains(Role.SUPERVISEUR_AGENCE))
                .sorted(Comparator.comparing(Utilisateur::getNom, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new EmployePresenceService.CompteConvertible(u.getId(), u.getNom(), u.getPrenom(), u.getEmail(), u.getTelephone(),
                        u.getRoles().stream().map(Role::name).sorted().toList()))
                .toList();
    }

    public record LieuRequete(
            @NotBlank @Size(max = 80) String nom,
            @Size(max = 255) String adresse,
            @Min(-90) @Max(90) Double latitude,
            @Min(-180) @Max(180) Double longitude,
            @Min(10) @Max(5000) Integer rayonMetres,
            Set<Long> responsableIds,
            Boolean actif) {
    }

    public record LieuReponse(Long id, String nom, String adresse, Double latitude, Double longitude, int rayonMetres,
                              String jetonPublic, boolean actif, List<Long> responsableIds, long employes,
                              List<BorneReponse> bornes) {
    }

    @Transactional(readOnly = true)
    public List<LieuReponse> listerLieux(UtilisateurPrincipal p) {
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        List<EmployePresence> tous = employes.findAll();
        List<BornePresence> toutesBornes = bornes.findAllByOrderByNomAsc();
        return lieux.findAllByOrderByNomAsc().stream()
                .filter(l -> perimetre == null || perimetre.contains(l.getId()))
                .map(l -> lieuReponse(l, tous, toutesBornes)).toList();
    }

    public LieuReponse creerLieu(LieuRequete r) {
        if (lieux.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Un lieu porte deja le nom " + r.nom().trim());
        }
        LieuPresence l = new LieuPresence();
        l.setJetonPublic(securite.jetonAleatoire());
        l.setSecretQr(securite.secretQr());
        appliquer(l, r);
        lieux.saveAndFlush(l);
        return lieuReponse(l, employes.findAll(), bornes.findAllByOrderByNomAsc());
    }

    public LieuReponse modifierLieu(Long id, LieuRequete r) {
        LieuPresence l = chargerLieu(id);
        if (lieux.existsByNomIgnoreCaseAndIdNot(r.nom().trim(), id)) {
            throw new BusinessException("Un lieu porte deja le nom " + r.nom().trim());
        }
        appliquer(l, r);
        lieux.flush();
        return lieuReponse(l, employes.findAll(), bornes.findAllByOrderByNomAsc());
    }

    /** Nouveau secret : les codes QR deja affiches ou photographies ne marchent plus. */
    public LieuReponse renouvelerSecret(Long id) {
        LieuPresence l = chargerLieu(id);
        l.setSecretQr(securite.secretQr());
        // Le jeton public du lieu change aussi : un ancien lien de pointage copie ne sert plus.
        l.setJetonPublic(securite.jetonAleatoire());
        return lieuReponse(l, employes.findAll(), bornes.findAllByOrderByNomAsc());
    }

    private void appliquer(LieuPresence l, LieuRequete r) {
        l.setNom(r.nom().trim());
        l.setAdresse(vide(r.adresse()));
        if ((r.latitude() == null) != (r.longitude() == null)) {
            throw new BusinessException("Indiquez la latitude et la longitude, ou aucune des deux");
        }
        l.setLatitude(r.latitude());
        l.setLongitude(r.longitude());
        if (r.rayonMetres() != null) {
            l.setRayonMetres(r.rayonMetres());
        }
        if (r.actif() != null) {
            l.setActif(r.actif());
        }
        Set<Long> responsables = r.responsableIds() == null ? Set.of() : r.responsableIds();
        for (Long id : responsables) {
            utilisateurs.findById(id).filter(u -> ContexteEntreprise.exiger().equals(u.getEntrepriseId()))
                    .orElseThrow(() -> new BusinessException("Un des responsables choisis n'existe pas"));
        }
        l.getResponsableIds().clear();
        l.getResponsableIds().addAll(responsables);
    }

    private LieuReponse lieuReponse(LieuPresence l, List<EmployePresence> tous, List<BornePresence> toutesBornes) {
        long nombre = tous.stream().filter(e -> e.isActif() && e.getLieux().stream().anyMatch(x -> x.getId().equals(l.getId())))
                .count();
        return new LieuReponse(l.getId(), l.getNom(), l.getAdresse(), l.getLatitude(), l.getLongitude(),
                l.getRayonMetres(), l.getJetonPublic(), l.isActif(),
                l.getResponsableIds().stream().sorted().toList(), nombre,
                toutesBornes.stream().filter(b -> b.getLieu().getId().equals(l.getId())).map(this::borneReponse).toList());
    }

    LieuPresence chargerLieu(Long id) {
        return lieux.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Lieu", id));
    }

    public record BorneReponse(Long id, Long lieuId, String nom, boolean appairee, String codeAppairage,
                               Instant codeExpireLe, Instant dernierContact, boolean actif) {
    }

    BorneReponse borneReponse(BornePresence b) {
        boolean codeValable = b.getCodeAppairage() != null && b.getCodeExpireLe() != null
                && Instant.now().isBefore(b.getCodeExpireLe());
        return new BorneReponse(b.getId(), b.getLieu().getId(), b.getNom(), b.getJetonEmpreinte() != null,
                codeValable ? b.getCodeAppairage() : null, codeValable ? b.getCodeExpireLe() : null,
                b.getDernierContact(), b.isActif());
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
