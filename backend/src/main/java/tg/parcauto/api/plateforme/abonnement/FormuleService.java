package tg.parcauto.api.plateforme.abonnement;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Catalogue des formules : prix mensuel de chaque module et limites de volume.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FormuleService {

    private final AbonnementRepository abonnements;
    private final FormuleRepository formules;
    private final tg.parcauto.api.common.audit.JournalActiviteService journal;
    private final PaiementAbonnementRepository paiements;
    private final tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient payGate;
    private final ParametresAbonnementService parametresAbonnement;

    public record FormuleVue(Long id, String nom, String description,
                             /** Prix mensuel de chaque module disponible (zero si non renseigne). */
                             Map<String, BigDecimal> prix,
                             Integer maxUtilisateurs, Integer maxVehicules, Integer maxAgences, Integer maxCaisses,
                             Integer maxEmployes, Integer maxEleves, boolean active, boolean miseEnAvant, int ordre,
                             /** Entreprises abonnees a cette formule. */
                             long abonnes) {
    }

    public record FormuleRequete(@NotBlank @Size(max = 60) String nom,
                                 @Size(max = 300) String description,
                                 @NotNull Map<ModuleApplicatif, @NotNull @PositiveOrZero BigDecimal> prix,
                                 @Min(1) Integer maxUtilisateurs, @Min(0) Integer maxVehicules,
                                 @Min(0) Integer maxAgences, @Min(0) Integer maxCaisses, @Min(0) Integer maxEmployes,
                                 @Min(0) Integer maxEleves,
                                 boolean active, boolean miseEnAvant, int ordre) {
    }

    /** Ce que voit l'entreprise pour choisir : formules ouvertes avec leurs prix par module, remises. */
    public record Offre(List<FormuleVue> formules, ParametresAbonnementService.ParametresVue parametres,
                        /** Vrai si le paiement en ligne (PayGate) est configure sur la plateforme. */
                        boolean paiementEnLigne) {
    }

    @Transactional(readOnly = true)
    public List<FormuleVue> formules(boolean seulementActives) {
        Map<Long, Long> abonnes = abonnements.findAll().stream()
                .filter(a -> !a.isEssai() && a.getFormule() != null)
                .collect(Collectors.groupingBy(a -> a.getFormule().getId(), Collectors.counting()));
        return formules.findAllByOrderByOrdreAscNomAsc().stream()
                .filter(f -> !seulementActives || f.isActive())
                .map(f -> vue(f, abonnes.getOrDefault(f.getId(), 0L)))
                .toList();
    }

    public FormuleVue creerFormule(FormuleRequete r) {
        if (formules.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Une formule porte deja le nom " + r.nom().trim());
        }
        Formule f = new Formule();
        appliquer(f, r);
        Formule enregistree = formules.save(f);
        tracerPrix(enregistree, Map.of());
        return vue(enregistree, 0);
    }

    public FormuleVue modifierFormule(Long id, FormuleRequete r) {
        Formule f = formule(id);
        if (formules.existsByNomIgnoreCaseAndIdNot(r.nom().trim(), id)) {
            throw new BusinessException("Une formule porte deja le nom " + r.nom().trim());
        }
        Map<ModuleApplicatif, BigDecimal> prixAvant = new EnumMap<>(ModuleApplicatif.class);
        prixAvant.putAll(f.getPrix());
        appliquer(f, r);
        tracerPrix(f, prixAvant);
        return vue(f, abonnements.countByFormuleId(id));
    }

    /**
     * Les prix par module sont une collection, que le journal automatique ne compare pas :
     * leur changement est trace ici, au journal general de la plateforme, apres validation.
     */
    private void tracerPrix(Formule f, Map<ModuleApplicatif, BigDecimal> avant) {
        Map<String, String> anciens = new java.util.LinkedHashMap<>();
        Map<String, String> nouveaux = new java.util.LinkedHashMap<>();
        Set<ModuleApplicatif> modules = EnumSet.noneOf(ModuleApplicatif.class);
        modules.addAll(avant.keySet());
        modules.addAll(f.getPrix().keySet());
        for (ModuleApplicatif m : modules) {
            BigDecimal a = avant.get(m);
            BigDecimal b = f.getPrix().get(m);
            if (a == null ? b != null : b == null || a.compareTo(b) != 0) {
                anciens.put("prix " + m.name(), a == null ? null : a.stripTrailingZeros().toPlainString());
                nouveaux.put("prix " + m.name(), b == null ? null : b.stripTrailingZeros().toPlainString());
            }
        }
        if (nouveaux.isEmpty()) {
            return;
        }
        boolean creation = avant.isEmpty();
        String detail = nouveaux.keySet().stream()
                .map(k -> k.substring(5) + " : " + (anciens.get(k) == null ? "—" : anciens.get(k)) + " → "
                        + (nouveaux.get(k) == null ? "retire" : nouveaux.get(k)))
                .collect(Collectors.joining(", "));
        journal.plateforme(creation ? "CREATION" : "MODIFICATION", "Formule", "Formule d'abonnement", f.getId(),
                "Prix de la formule « " + f.getNom() + " » " + (creation ? "fixes" : "modifies") + " (" + detail + ")",
                creation ? null : anciens, nouveaux);
    }

    /** Une formule deja utilisee ne se supprime pas : on la desactive pour ne plus la proposer. */
    public void supprimerFormule(Long id) {
        Formule f = formule(id);
        if (abonnements.countByFormuleId(id) > 0 || paiements.countByFormuleId(id) > 0) {
            throw new BusinessException("La formule " + f.getNom()
                    + " a deja servi : desactivez-la plutot pour ne plus la proposer");
        }
        formules.delete(f);
    }

    @Transactional(readOnly = true)
    public Offre offre() {
        return new Offre(formules(true), parametresAbonnement.parametresVue(), payGate.actif());
    }

    Formule formule(Long id) {
        return formules.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Formule", id));
    }

    Formule formuleOuverte(Long id) {
        Formule f = formule(id);
        if (!f.isActive()) {
            throw new BusinessException("La formule " + f.getNom() + " n'est plus proposee");
        }
        return f;
    }

    private void appliquer(Formule f, FormuleRequete r) {
        f.setNom(r.nom().trim());
        f.setDescription(vide(r.description()));
        Map<ModuleApplicatif, BigDecimal> prix = new EnumMap<>(ModuleApplicatif.class);
        r.prix().forEach((m, v) -> {
            if (m != null && v != null) {
                prix.put(m, v);
            }
        });
        f.getPrix().clear();
        f.getPrix().putAll(prix);
        f.setMaxUtilisateurs(r.maxUtilisateurs());
        f.setMaxVehicules(r.maxVehicules());
        f.setMaxAgences(r.maxAgences());
        f.setMaxCaisses(r.maxCaisses());
        f.setMaxEmployes(r.maxEmployes());
        f.setMaxEleves(r.maxEleves());
        f.setActive(r.active());
        f.setMiseEnAvant(r.miseEnAvant());
        f.setOrdre(r.ordre());
    }

    private FormuleVue vue(Formule f, long abonnes) {
        Map<String, BigDecimal> prix = new java.util.LinkedHashMap<>();
        Arrays.stream(ModuleApplicatif.values()).filter(ModuleApplicatif::isDisponible)
                .forEach(m -> prix.put(m.name(), f.prixDe(m)));
        return new FormuleVue(f.getId(), f.getNom(), f.getDescription(), prix,
                f.getMaxUtilisateurs(), f.getMaxVehicules(), f.getMaxAgences(), f.getMaxCaisses(),
                f.getMaxEmployes(), f.getMaxEleves(), f.isActive(), f.isMiseEnAvant(), f.getOrdre(), abonnes);
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
