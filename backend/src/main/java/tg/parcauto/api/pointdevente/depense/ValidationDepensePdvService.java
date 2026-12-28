package tg.parcauto.api.pointdevente.depense;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.CircuitDepensesCaisse;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Validation des depenses de caisse : visa du gerant, puis approbation de l'administrateur,
 * qui fait sortir l'argent.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ValidationDepensePdvService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final DepensePdvRepository repository;
    private final CaisseService caisseService;
    private final tg.parcauto.api.pointdevente.reserve.FondsReserveService fondsReserve;
    private final DepensePdvService depenses;

    public record MotifRefus(@NotBlank @Size(max = 255) String motif) {
    }

    /** Depenses de caisse qui attendent une validation de cet utilisateur (gerant : son visa ; administrateur : tout). */
    @Transactional(readOnly = true)
    public List<DepensePdvService.Reponse> aValider(UtilisateurPrincipal u) {
        List<DepensePdv.Statut> statuts = CircuitDepensesCaisse.administrateur(u)
                ? List.of(DepensePdv.Statut.ATTENTE_GERANT, DepensePdv.Statut.ATTENTE_ADMIN)
                : CircuitDepensesCaisse.gerant(u) ? List.of(DepensePdv.Statut.ATTENTE_GERANT) : List.of();
        return statuts.isEmpty() ? List.of() : repository.enAttente(statuts).stream().map(DepensePdvService.Reponse::de).toList();
    }

    /**
     * Validation : le gerant vise une depense en attente de son visa ; l'administrateur
     * l'approuve (a l'une ou l'autre etape), ce qui fait sortir les especes de la caisse.
     */
    public DepensePdvService.Reponse valider(Long id, UtilisateurPrincipal u) {
        return valider(id, u, null);
    }

    /**
     * Meme validation, avec la version de la depense vue a l'ecran : si elle a
     * change depuis (libelle, beneficiaire, justificatif...), l'approbation est refusee.
     */
    public DepensePdvService.Reponse valider(Long id, UtilisateurPrincipal u, Integer versionVue) {
        DepensePdv d = depenses.charger(id);
        if (!d.getStatut().enAttente()) {
            throw new BusinessException("La depense " + d.getNumero() + " n'attend plus de validation");
        }
        if (versionVue != null && !versionVue.equals(d.getVersion())) {
            throw new BusinessException("La depense " + d.getNumero()
                    + " a ete modifiee depuis son affichage : actualisez la liste avant de la valider");
        }
        Instant maintenant = Instant.now();
        if (!CircuitDepensesCaisse.administrateur(u)) {
            CircuitDepensesCaisse.exigerVisa(u);
            if (d.getStatut() != DepensePdv.Statut.ATTENTE_GERANT) {
                throw new BusinessException("La depense " + d.getNumero() + " attend la validation de l'administrateur");
            }
            d.setStatut(DepensePdv.Statut.ATTENTE_ADMIN);
            d.setViseePar(u.getNomComplet());
            d.setViseeLe(maintenant);
            repository.flush();
            return DepensePdvService.Reponse.de(d);
        }
        if (d.getViseePar() == null) {
            d.setViseePar(u.getNomComplet());
            d.setViseeLe(maintenant);
        }
        // L'argent sort maintenant : la depense compte a la date de l'approbation.
        d.setDateDepense(LocalDate.now(FUSEAU));
        if (d.getMode() == ModeSortie.RESERVE) {
            fondsReserve.exigerDisponible(d.getMontant(), d.getMontant());
            d.setStatut(DepensePdv.Statut.VALIDE);
            d.setApprouveePar(u.getNomComplet());
            d.setApprouveeLe(maintenant);
            repository.flush();
            return DepensePdvService.Reponse.de(d);
        }
        MouvementCaisse sortie = caisseService.sortieApprouvee(d.getSession(), d.getMontant(), DepensePdvService.motifSortie(d), u);
        d.setSession(sortie.getSession());
        d.setMouvementCaisse(sortie);
        d.setStatut(DepensePdv.Statut.VALIDE);
        d.setApprouveePar(u.getNomComplet());
        d.setApprouveeLe(maintenant);
        repository.flush();
        return DepensePdvService.Reponse.de(d);
    }

    /** Refus : le gerant a l'etape de son visa, l'administrateur a toute etape. Rien n'est sorti de la caisse. */
    public DepensePdvService.Reponse refuser(Long id, String motif, UtilisateurPrincipal u) {
        DepensePdv d = depenses.charger(id);
        if (!d.getStatut().enAttente()) {
            throw new BusinessException("La depense " + d.getNumero() + " n'attend plus de validation");
        }
        if (!CircuitDepensesCaisse.administrateur(u)) {
            CircuitDepensesCaisse.exigerVisa(u);
            if (d.getStatut() != DepensePdv.Statut.ATTENTE_GERANT) {
                throw new BusinessException("La depense " + d.getNumero() + " attend la decision de l'administrateur");
            }
        }
        d.setStatut(DepensePdv.Statut.REFUSEE);
        d.setRefuseePar(u.getNomComplet());
        d.setRefuseeLe(Instant.now());
        d.setMotifRefus(motif.trim());
        repository.flush();
        return DepensePdvService.Reponse.de(d);
    }

    private static String motif(String q) {
        return q == null || q.isBlank() ? null : tg.parcauto.api.common.SpecificationUtils.motif(q);
    }
}
