package tg.parcauto.api.plateforme.abonnement;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;

/**
 * Reglages des abonnements, communs a toute la plateforme : devise, essai, grace, rappel,
 * remises et textes des factures.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ParametresAbonnementService {

    private final ParametresAbonnementRepository parametresRepository;

    public record ParametresVue(String devise, int dureeEssaiJours, int joursGrace, int joursRappel,
                                BigDecimal remiseTrimestrielle, BigDecimal remiseSemestrielle,
                                BigDecimal remiseAnnuelle, String instructionsPaiement, String mentionsFacture) {
    }

    public record ParametresRequete(@NotBlank @Size(max = 10) String devise,
                                    @Min(0) @Max(365) int dureeEssaiJours,
                                    @Min(0) @Max(90) int joursGrace,
                                    @Min(0) @Max(60) int joursRappel,
                                    @NotNull @PositiveOrZero @Max(90) BigDecimal remiseTrimestrielle,
                                    @NotNull @PositiveOrZero @Max(90) BigDecimal remiseSemestrielle,
                                    @NotNull @PositiveOrZero @Max(90) BigDecimal remiseAnnuelle,
                                    @Size(max = 2000) String instructionsPaiement,
                                    @Size(max = 2000) String mentionsFacture) {
    }

    @Transactional(readOnly = true)
    public ParametresAbonnement parametres() {
        return parametresRepository.findById(1L).orElseGet(ParametresAbonnement::new);
    }

    @Transactional(readOnly = true)
    public ParametresVue parametresVue() {
        return vue(parametres());
    }

    public ParametresVue modifierParametres(ParametresRequete r) {
        ParametresAbonnement p = parametresRepository.findById(1L)
                .orElseThrow(() -> new BusinessException("Reglages des abonnements introuvables"));
        p.setDevise(r.devise().trim());
        p.setDureeEssaiJours(r.dureeEssaiJours());
        p.setJoursGrace(r.joursGrace());
        p.setJoursRappel(r.joursRappel());
        p.setRemiseTrimestrielle(r.remiseTrimestrielle());
        p.setRemiseSemestrielle(r.remiseSemestrielle());
        p.setRemiseAnnuelle(r.remiseAnnuelle());
        p.setInstructionsPaiement(vide(r.instructionsPaiement()));
        p.setMentionsFacture(vide(r.mentionsFacture()));
        return vue(p);
    }

    private ParametresVue vue(ParametresAbonnement p) {
        return new ParametresVue(p.getDevise(), p.getDureeEssaiJours(), p.getJoursGrace(), p.getJoursRappel(),
                p.getRemiseTrimestrielle(), p.getRemiseSemestrielle(), p.getRemiseAnnuelle(),
                p.getInstructionsPaiement(), p.getMentionsFacture());
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
