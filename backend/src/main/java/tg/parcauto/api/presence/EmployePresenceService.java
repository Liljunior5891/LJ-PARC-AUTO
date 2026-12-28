package tg.parcauto.api.presence;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Employes qui pointent : fiche, lieux et code PIN.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EmployePresenceService {

    private final tg.parcauto.api.plateforme.abonnement.LimiteFormuleService limites;
    private final EmployePresenceRepository employes;
    private final LieuPresenceRepository lieux;
    private final UtilisateurRepository utilisateurs;
    private final NumerotationService numerotation;
    private final SecuritePresence securite;
    private final PerimetrePresenceService perimetrePresence;

    public record EmployeRequete(
            @NotBlank @Size(max = 80) String nom,
            @Size(max = 80) String prenom,
            @Size(max = 30) String telephone,
            @Email @Size(max = 150) String email,
            @Size(max = 80) String fonction,
            @Size(max = 80) String service,
            LocalDate dateEmbauche,
            Set<Long> lieuIds,
            /** Compte utilisateur converti en employe. */
            Long utilisateurId,
            Boolean actif) {
    }

    public record LieuCourt(Long id, String nom) {
        static LieuCourt de(LieuPresence l) {
            return new LieuCourt(l.getId(), l.getNom());
        }
    }

    public record EmployeReponse(Long id, String matricule, String nom, String prenom, String nomComplet,
                                 String telephone, String email, String fonction, String service,
                                 LocalDate dateEmbauche, Long utilisateurId, String utilisateurEmail,
                                 boolean actif, List<LieuCourt> lieux) {
    }

    /** Employe enregistre, avec son PIN en clair : montre une seule fois. */
    public record EmployeAvecPin(EmployeReponse employe, String pin) {
    }

    @Transactional(readOnly = true)
    public List<EmployeReponse> listerEmployes(UtilisateurPrincipal p) {
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        return employes.findAllByOrderByNomAscPrenomAsc().stream().filter(e -> PerimetrePresenceService.visible(e, perimetre))
                .map(this::reponse).toList();
    }

    @Transactional(readOnly = true)
    public EmployeReponse employe(Long id, UtilisateurPrincipal p) {
        EmployePresence e = chargerEmploye(id);
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        return reponse(e);
    }

    public EmployeAvecPin creerEmploye(EmployeRequete r, UtilisateurPrincipal p) {
        limites.verifierLimite(tg.parcauto.api.plateforme.abonnement.Ressource.EMPLOYES);
        EmployePresence e = new EmployePresence();
        e.setMatricule(numerotation.prochainNumero("EMP"));
        appliquer(e, r, p);
        String pin = attribuerPin(e);
        employes.saveAndFlush(e);
        return new EmployeAvecPin(reponse(e), pin);
    }

    public EmployeReponse modifierEmploye(Long id, EmployeRequete r, UtilisateurPrincipal p) {
        EmployePresence e = chargerEmploye(id);
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        appliquer(e, r, p);
        employes.flush();
        return reponse(e);
    }

    /** Nouveau PIN (oublie, divulgue) : l'ancien ne marche plus. */
    public EmployeAvecPin reinitialiserPin(Long id, UtilisateurPrincipal p) {
        EmployePresence e = chargerEmploye(id);
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        String pin = attribuerPin(e);
        employes.flush();
        return new EmployeAvecPin(reponse(e), pin);
    }

    private void appliquer(EmployePresence e, EmployeRequete r, UtilisateurPrincipal p) {
        e.setNom(r.nom().trim());
        e.setPrenom(vide(r.prenom()));
        e.setTelephone(vide(r.telephone()));
        e.setEmail(vide(r.email()));
        e.setFonction(vide(r.fonction()));
        e.setService(vide(r.service()));
        e.setDateEmbauche(r.dateEmbauche());
        if (r.actif() != null) {
            if (r.actif() && !e.isActif() && e.getId() != null) {
                limites.verifierLimite(tg.parcauto.api.plateforme.abonnement.Ressource.EMPLOYES);
            }
            if (r.actif() != e.isActif()) {
                e.setDesactiveLe(r.actif() ? null : LocalDate.now(PointageService.FUSEAU));
            }
            e.setActif(r.actif());
        }
        if (r.utilisateurId() != null && !r.utilisateurId().equals(e.getUtilisateurId())) {
            utilisateurs.findById(r.utilisateurId())
                    .filter(u -> ContexteEntreprise.exiger().equals(u.getEntrepriseId()))
                    .orElseThrow(() -> new BusinessException("Le compte utilisateur choisi n'existe pas"));
            employes.findByUtilisateurId(r.utilisateurId()).filter(autre -> !autre.getId().equals(e.getId()))
                    .ifPresent(autre -> {
                        throw new BusinessException("Ce compte est deja relie a l'employe " + autre.nomComplet());
                    });
        }
        e.setUtilisateurId(r.utilisateurId());
        Set<Long> demandes = r.lieuIds() == null ? Set.of() : r.lieuIds();
        List<LieuPresence> choisis = lieux.findAllById(demandes);
        if (choisis.size() != demandes.size()) {
            throw new BusinessException("Un des lieux choisis n'existe pas");
        }
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        if (perimetre != null) {
            // Un responsable ne gere que ses lieux : ceux d'un autre responsable restent tels quels.
            Set<Long> dejaHors = e.getLieux().stream().map(LieuPresence::getId)
                    .filter(id -> !perimetre.contains(id)).collect(java.util.stream.Collectors.toSet());
            if (choisis.stream().anyMatch(l -> !perimetre.contains(l.getId()) && !dejaHors.contains(l.getId()))) {
                throw new BusinessException("Vous ne pouvez rattacher l'employe qu'a vos propres lieux");
            }
            if (choisis.stream().noneMatch(l -> perimetre.contains(l.getId()))) {
                throw new BusinessException("Rattachez l'employe a l'un de vos lieux");
            }
            List<LieuPresence> gardes = e.getLieux().stream().filter(l -> dejaHors.contains(l.getId())).toList();
            e.getLieux().clear();
            e.getLieux().addAll(gardes);
            choisis.stream().filter(l -> perimetre.contains(l.getId())).forEach(e.getLieux()::add);
            return;
        }
        e.getLieux().clear();
        e.getLieux().addAll(choisis);
    }

    /** PIN a 6 chiffres, unique dans l'entreprise. */
    private String attribuerPin(EmployePresence e) {
        Long entreprise = ContexteEntreprise.exiger();
        for (int essai = 0; essai < 50; essai++) {
            String pin = securite.nouveauPin();
            String empreinte = securite.empreintePin(entreprise, pin);
            if (!employes.existsByPinEmpreinte(empreinte)) {
                e.setPinEmpreinte(empreinte);
                return pin;
            }
        }
        throw new IllegalStateException("Aucun PIN libre trouve");
    }

    /** Comptes utilisateurs pas encore relies a un employe, pour la conversion. */
    public record CompteConvertible(Long id, String nom, String prenom, String email, String telephone, List<String> roles) {
    }

    @Transactional(readOnly = true)
    public List<CompteConvertible> comptesConvertibles() {
        Set<Long> relies = employes.findAll().stream().map(EmployePresence::getUtilisateurId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        return utilisateurs.findAll().stream()
                .filter(u -> ContexteEntreprise.exiger().equals(u.getEntrepriseId()))
                .filter(u -> u.isActif() && !relies.contains(u.getId()))
                .filter(u -> u.getRoles().stream().noneMatch(r -> r == Role.SUPER_ADMIN))
                .sorted(Comparator.comparing(Utilisateur::getNom, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new CompteConvertible(u.getId(), u.getNom(), u.getPrenom(), u.getEmail(), u.getTelephone(),
                        u.getRoles().stream().map(Role::name).sorted().toList()))
                .toList();
    }

    private EmployeReponse reponse(EmployePresence e) {
        String compte = e.getUtilisateurId() == null ? null
                : utilisateurs.findById(e.getUtilisateurId()).map(Utilisateur::getEmail).orElse(null);
        return new EmployeReponse(e.getId(), e.getMatricule(), e.getNom(), e.getPrenom(), e.nomComplet(),
                e.getTelephone(), e.getEmail(), e.getFonction(), e.getService(), e.getDateEmbauche(),
                e.getUtilisateurId(), compte, e.isActif(),
                e.getLieux().stream().sorted(Comparator.comparing(LieuPresence::getNom)).map(LieuCourt::de).toList());
    }

    EmployePresence chargerEmploye(Long id) {
        return employes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Employe", id));
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
