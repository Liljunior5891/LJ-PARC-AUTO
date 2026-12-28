package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Utilisateur;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Financeurs d'un compte : leur taux de financement et leur part de marge.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FinanceurCompteService {

    private final PerimetreCompteRepository perimetres;
    private final FinanceurCompteRepository financeurs;
    private final ReglagePdvService reglages;
    private final tg.parcauto.api.pointdevente.associe.AssocieService associesService;
    private final AlerteCompteService alertesComptes;
    private final CalculCompteSpecialService calculs;
    private final CompteSpecialService comptesSpeciaux;

    public record FinanceurRequete(@NotNull Long associeId,
                                   @NotNull @Positive @DecimalMax("100") BigDecimal tauxFinancement,
                                   @DecimalMin("0") @DecimalMax("100") BigDecimal tauxMarge) {
    }

    /** {@code tauxMarge} : sa part de marge sur ces produits ; nul = egale au taux de financement. */
    public record FinanceursRequete(@NotNull List<@Valid FinanceurRequete> financeurs, boolean marges) {
    }

    /** Remplace les financeurs et leurs taux ; le total ne depasse pas 100 %, le reste revient a l'entreprise. */
    public CompteSpecialService.Detail remplacerFinanceurs(Long id, FinanceursRequete r) {
        alertesComptes.oublierAlertes();
        reglages.exigerAssocies();
        CompteSpecial c = comptesSpeciaux.charger(id);
        Set<Long> associes = comptesSpeciaux.comptesAssocies().stream().map(Utilisateur::getId).collect(Collectors.toSet());
        Set<Long> vus = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (FinanceurRequete f : r.financeurs()) {
            if (!associes.contains(f.associeId())) {
                throw ResourceNotFoundException.of("Associe", f.associeId());
            }
            if (!vus.add(f.associeId())) {
                throw new BusinessException("Un associe figure deux fois parmi les financeurs");
            }
            total = total.add(f.tauxFinancement());
        }
        if (total.compareTo(CalculCompte.CENT) > 0) {
            throw new BusinessException("Les taux de financement depassent 100 % (" + total.stripTrailingZeros().toPlainString() + " %)");
        }
        List<FinanceurCompte> actuels = financeurs.findByCompteIdOrderById(id);
        // Un financeur qui a encore de l'argent dans le compte ne sort que par un depart :
        // le retirer de la liste ferait passer son argent a l'entreprise sans le lui verser.
        if (actuels.stream().anyMatch(f -> !vus.contains(f.getAssocieId()))) {
            Map<Long, BigDecimal> nets = calculs.calculer(c, calculs.contexte()).apportsParFinanceur();
            for (FinanceurCompte f : actuels) {
                BigDecimal net = nets.getOrDefault(f.getAssocieId(), BigDecimal.ZERO);
                if (!vus.contains(f.getAssocieId()) && net.abs().compareTo(BigDecimal.ONE) >= 0) {
                    throw new BusinessException(comptesSpeciaux.nomAssocie(f.getAssocieId()) + " a encore " + CompteSpecialService.entier(net)
                            + " F dans ce compte : enregistrez son depart pour lui verser son avoir");
                }
            }
        }
        Map<Long, FinanceurCompte> parAssocie = actuels.stream()
                .collect(Collectors.toMap(FinanceurCompte::getAssocieId, Function.identity()));
        for (FinanceurCompte f : actuels) {
            if (!vus.contains(f.getAssocieId())) {
                financeurs.delete(f);
            }
        }
        financeurs.flush();
        for (FinanceurRequete demande : r.financeurs()) {
            FinanceurCompte f = parAssocie.get(demande.associeId());
            if (f == null) {
                f = new FinanceurCompte();
                f.setCompte(c);
                f.setAssocieId(demande.associeId());
            }
            f.setTauxFinancement(demande.tauxFinancement().setScale(2, RoundingMode.HALF_UP));
            financeurs.save(f);
        }
        financeurs.flush();
        if (r.marges()) {
            BigDecimal totalMarge = r.financeurs().stream()
                    .map(f -> f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge()).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (totalMarge.compareTo(CalculCompte.CENT) > 0) {
                throw new BusinessException("Les parts de marge depassent 100 %");
            }
            List<PerimetreCompte> lignes = perimetres.toutes().stream()
                    .filter(p -> p.getCompte().getId().equals(id) && p.getRetireLe() == null).toList();
            List<Long> arts = lignes.stream().filter(p -> p.getArticle() != null).map(p -> p.getArticle().getId()).toList();
            List<Long> cats = lignes.stream().filter(p -> p.getCategorie() != null).map(p -> p.getCategorie().getId()).toList();
            // Les retires d'abord (leurs parts liberent la place), puis les financeurs gardes.
            for (FinanceurCompte f : actuels) {
                if (!vus.contains(f.getAssocieId())) {
                    associesService.fixerParts(f.getAssocieId(), arts, cats, BigDecimal.ZERO);
                }
            }
            for (FinanceurRequete f : r.financeurs()) {
                associesService.fixerParts(f.associeId(), arts, cats, BigDecimal.ZERO);
            }
            for (FinanceurRequete f : r.financeurs()) {
                associesService.fixerParts(f.associeId(), arts, cats, f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge());
            }
        }
        return comptesSpeciaux.detail(id);
    }
}
