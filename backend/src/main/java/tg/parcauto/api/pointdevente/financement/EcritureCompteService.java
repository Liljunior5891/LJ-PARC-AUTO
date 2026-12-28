package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ecritures d'un compte : capital d'ouverture, argent de l'entreprise, stock repris ou rendu.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EcritureCompteService {

    private final FinanceurCompteRepository financeurs;
    private final EcritureCompteRepository ecritures;
    private final UtilisateurRepository utilisateurs;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final AlerteCompteService alertesComptes;
    private final CompteSpecialService comptesSpeciaux;

    /** Capital d'ouverture (d'un associe, ou de l'entreprise si associeId est nul) ou affectation de l'entreprise. */
    public record EcritureRequete(@NotNull EcritureCompte.Type type, Long associeId,
                                  @NotNull @Positive BigDecimal montant, @Size(max = 255) String libelle) {
    }

    public record Annulation(@NotBlank @Size(max = 500) String motif) {
    }

    /** Capital d'ouverture d'un financeur (ou de l'entreprise), ou affectation d'argent de l'entreprise. */
    public CompteSpecialService.Detail ecrire(Long id, EcritureRequete r, UtilisateurPrincipal auteur) {
        alertesComptes.oublierAlertes();
        reglages.exigerAssocies();
        CompteSpecial c = comptesSpeciaux.charger(id);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        if (r.type() != EcritureCompte.Type.OUVERTURE && r.type() != EcritureCompte.Type.AFFECTATION) {
            throw new BusinessException("Seuls le capital d'ouverture et l'affectation de l'entreprise se saisissent a la main");
        }
        if (r.type() == EcritureCompte.Type.AFFECTATION && r.associeId() != null) {
            throw new BusinessException("L'affectation vient de l'entreprise ; l'argent d'un associe entre par un apport de fonds");
        }
        String financeurNom = "Entreprise";
        if (r.associeId() != null) {
            if (financeurs.findByCompteIdOrderById(id).stream().noneMatch(f -> f.getAssocieId().equals(r.associeId()))) {
                throw new BusinessException("Cet associe ne finance pas le compte " + c.getNom());
            }
            financeurNom = utilisateurs.findById(r.associeId()).map(Utilisateur::nomComplet).orElse("Associe");
        }
        EcritureCompte e = nouvelle(c, r.type(), CalculCompte.arrondi(r.montant()), Instant.now(), auteur);
        e.setAssocieId(r.associeId());
        e.setFinanceurNom(financeurNom);
        e.setLibelle(r.libelle() == null || r.libelle().isBlank()
                ? r.type().getLibelle() + " - " + financeurNom : r.libelle().trim());
        ecritures.save(e);
        return comptesSpeciaux.detail(id);
    }

    /** Annule une ecriture saisie a la main ; le stock repris ou rendu suit le perimetre et ne s'annule pas. */
    public CompteSpecialService.Detail annulerEcriture(Long id, Long ecritureId, String motif, UtilisateurPrincipal auteur) {
        alertesComptes.oublierAlertes();
        reglages.exigerAssocies();
        EcritureCompte e = ecritures.findById(ecritureId)
                .filter(x -> x.getCompte().getId().equals(id))
                .orElseThrow(() -> ResourceNotFoundException.of("Ecriture", ecritureId));
        if (e.getType() == EcritureCompte.Type.STOCK_REPRIS || e.getType() == EcritureCompte.Type.STOCK_RENDU) {
            throw new BusinessException("Le stock repris ou rendu suit les produits du compte : modifiez-les plutot");
        }
        if (e.getStatut() == EcritureCompte.Statut.ANNULE) {
            throw new BusinessException("L'ecriture " + e.getNumero() + " est deja annulee");
        }
        e.setStatut(EcritureCompte.Statut.ANNULE);
        e.setAnnuleLe(Instant.now());
        e.setAnnuleParNom(auteur.getNomComplet());
        e.setMotifAnnulation(motif.trim());
        return comptesSpeciaux.detail(id);
    }

    void ecrireStock(Long compteId, EcritureCompte.Type type, List<Long> ids, Map<Long, BigDecimal> valeurs,
                             Map<Long, String> noms, Instant maintenant, UtilisateurPrincipal auteur) {
        BigDecimal total = ids.stream().map(valeurs::get).reduce(BigDecimal.ZERO, BigDecimal::add);
        EcritureCompte e = nouvelle(comptesSpeciaux.charger(compteId), type,
                type == EcritureCompte.Type.STOCK_REPRIS ? total.negate() : total, maintenant, auteur);
        String detail = ids.stream().map(noms::get).sorted().collect(Collectors.joining(", "));
        e.setLibelle(tronquer(type.getLibelle() + " au cout d'achat : " + detail, 255));
        ecritures.save(e);
    }

    private EcritureCompte nouvelle(CompteSpecial c, EcritureCompte.Type type, BigDecimal montant, Instant date,
                                    UtilisateurPrincipal auteur) {
        EcritureCompte e = new EcritureCompte();
        e.setCompte(c);
        e.setNumero(numerotation.prochainNumero("CSE"));
        e.setType(type);
        e.setMontant(montant);
        e.setDateEcriture(date);
        e.setAuteurNom(auteur.getNomComplet());
        return e;
    }

    private static String tronquer(String texte, int max) {
        return texte.length() <= max ? texte : texte.substring(0, max - 1) + "…";
    }
}
