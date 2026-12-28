package tg.parcauto.api.agence.depense;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.tresorerie.CompteAgence;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Charges recurrentes des agences et depenses generees chaque mois.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ChargeRecurrenteService {

    private final DepenseAgenceRepository repository;
    private final CategorieDepenseAgenceRepository categories;
    private final ChargeRecurrenteRepository recurrentes;
    private final PerimetreAgence perimetre;
    private final RegistreService registre;
    private final AuditAgenceService audit;
    private final CompteDepenseAgenceService comptesDepense;
    private final DepenseAgenceService depenses;

    public record RecurrenteRequete(@NotNull Long agenceId, @NotNull Long categorieId, @NotBlank @Size(max = 120) String libelle,
                                    @NotNull @Positive Long montant, @Min(1) @Max(28) Integer jourEcheance, Boolean actif) {
    }

    public record RecurrenteDto(Long id, Long agenceId, Long categorieId, String categorieNom, String libelle, long montant,
                                int jourEcheance, boolean actif, boolean regleeCeMois) {
    }

    public record Generation(String mois, List<DepenseAgenceService.DepenseDto> creees, List<String> dejaReglees) {
    }

    @Transactional(readOnly = true)
    public List<RecurrenteDto> recurrentes(Long agenceId, String mois) {
        refuserAuCaissier();
        Agence agence = perimetre.exiger(agenceId);
        String periode = mois == null || mois.isBlank() ? YearMonth.from(registre.journee(Instant.now())).toString() : YearMonth.parse(mois).toString();
        Map<Long, String> noms = categories.findAll().stream().collect(Collectors.toMap(CategorieDepenseAgence::getId, CategorieDepenseAgence::getNom));
        return recurrentes.findByAgenceIdOrderByLibelleAsc(agence.getId()).stream()
                .map(r -> new RecurrenteDto(r.getId(), r.getAgenceId(), r.getCategorieId(), noms.get(r.getCategorieId()), r.getLibelle(),
                        r.getMontant(), r.getJourEcheance(), r.isActif(), repository.dejaReglee(r.getId(), periode)))
                .toList();
    }

    public RecurrenteDto enregistrerRecurrente(Long id, RecurrenteRequete r) {
        Agence agence = perimetre.exiger(r.agenceId());
        categories.findById(r.categorieId()).orElseThrow(() -> ResourceNotFoundException.of("Catégorie", r.categorieId()));
        ChargeRecurrente c = id == null ? new ChargeRecurrente() : depenses.recurrente(id, agence);
        if (id == null) {
            c.setAgenceId(agence.getId());
        }
        c.setCategorieId(r.categorieId());
        c.setLibelle(r.libelle().trim());
        c.setMontant(r.montant());
        c.setJourEcheance(r.jourEcheance() == null ? 1 : r.jourEcheance());
        if (r.actif() != null) {
            c.setActif(r.actif());
        }
        c = recurrentes.save(c);
        audit.tracer(agence.getId(), id == null ? "CREATION" : "MODIFICATION", "CHARGE_RECURRENTE", c.getId(),
                "Charge récurrente " + c.getLibelle() + " : " + RegistreService.francs(c.getMontant()) + " par mois", null, r);
        String periode = YearMonth.from(registre.journee(Instant.now())).toString();
        String categorie = categories.findById(c.getCategorieId()).map(CategorieDepenseAgence::getNom).orElse(null);
        return new RecurrenteDto(c.getId(), c.getAgenceId(), c.getCategorieId(), categorie, c.getLibelle(), c.getMontant(),
                c.getJourEcheance(), c.isActif(), repository.dejaReglee(c.getId(), periode));
    }

    /**
     * Regle toutes les charges recurrentes actives du mois qui ne le sont pas
     * encore, depuis le compte choisi. Lancee deux fois, elle ne cree rien de plus.
     */
    public Generation generer(Long agenceId, String mois, Long compteId, UtilisateurPrincipal auteur) {
        refuserAuCaissier();
        Agence agence = perimetre.exiger(agenceId);
        YearMonth m = mois == null || mois.isBlank() ? YearMonth.from(registre.journee(Instant.now())) : YearMonth.parse(mois);
        List<DepenseAgenceService.DepenseDto> creees = new ArrayList<>();
        List<String> deja = new ArrayList<>();
        for (ChargeRecurrente r : recurrentes.findByAgenceIdOrderByLibelleAsc(agence.getId())) {
            if (!r.isActif()) {
                continue;
            }
            if (repository.dejaReglee(r.getId(), m.toString())) {
                deja.add(r.getLibelle());
                continue;
            }
            CategorieDepenseAgence categorie = categories.findById(r.getCategorieId()).orElseThrow();
            CompteAgence compte = comptesDepense.compteDebite(agence, compteId, r.getMontant(), auteur);
            DepenseAgence d = new DepenseAgence();
            d.setRecurrenteId(r.getId());
            d.setPeriode(m.toString());
            creees.add(depenses.enregistrer(d, agence, categorie, r.getLibelle() + " - " + SyntheseDepenseAgenceService.libelleMois(m), r.getMontant(), compte, null, null,
                    "Charge récurrente générée", auteur));
        }
        if (!creees.isEmpty()) {
            audit.tracer(agence.getId(), "GENERATION", "CHARGE_RECURRENTE", null, creees.size() + " charge(s) récurrente(s) de "
                    + SyntheseDepenseAgenceService.libelleMois(m) + " réglée(s), " + RegistreService.francs(creees.stream().mapToLong(DepenseAgenceService.DepenseDto::montant).sum()), null,
                    creees.stream().map(DepenseAgenceService.DepenseDto::numero).toList());
        }
        return new Generation(m.toString(), creees, deja);
    }

    /** Le caissier ne fait que de petites depenses : les charges recurrentes ne le concernent pas. */
    private static void refuserAuCaissier() {
        if (CompteDepenseAgenceService.caissierSeul()) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Les charges récurrentes sont réservées au superviseur et à l'administrateur");
        }
    }
}
