package tg.parcauto.api.pointdevente.tresorerie;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Solde du coffre de chaque gerant, verifie avant toute sortie d'especes.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CoffreService {

    private final RemiseCaisseRepository remises;
    private final DegagementCoffreRepository degagements;
    private final ReglagePdvService reglages;
    private final UtilisateurRepository utilisateurs;
    private final tg.parcauto.api.pointdevente.depense.DepensePdvRepository depenses;
    private final tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository reglementsFournisseurs;
    /** Versements aux associes : ils sortent du coffre du gerant ou du compte de l'entreprise. */
    private final tg.parcauto.api.pointdevente.associe.DepotAssocieRepository depotsAssocies;
    /** Retraits de capital des financeurs des produits finances (comptes speciaux). */
    private final tg.parcauto.api.pointdevente.financement.RetraitCompteRepository retraitsComptes;
    /** Avances versees aux fournisseurs (coffre, banque) et remboursements d'avance (banque). */
    private final tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository avancesFournisseurs;
    /** Apports de fonds des associes : ils entrent a la banque ou dans le coffre d'un gerant. */
    private final tg.parcauto.api.pointdevente.apport.ApportPdvRepository apports;

    public record SoldeCoffre(Long gerantId, String gerantNom, BigDecimal solde) {
    }

    /**
     * Paiement d'une depense ou d'un fournisseur depuis le coffre : le gerant
     * connecte paie avec son propre coffre, dans la limite de son solde.
     * Renvoie l'identifiant du coffre debite.
     */
    @Transactional(readOnly = true)
    public Long exigerCoffre(UtilisateurPrincipal payeur, BigDecimal montant) {
        if (!reglages.lire().circuitCaisseActif()) {
            throw new BusinessException("Le coffre du gerant n'existe qu'avec le circuit des especes, active dans les reglages");
        }
        boolean gerant = payeur.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.GERANT.authority()));
        if (!gerant || estAdministrateur(payeur)) {
            throw new BusinessException("Seul un gerant paie depuis son coffre : choisissez la caisse ou la banque");
        }
        BigDecimal solde = solde(payeur.getId());
        if (montant.compareTo(solde) > 0) {
            throw new BusinessException("Votre coffre ne contient que " + entier(solde) + " F");
        }
        return payeur.getId();
    }

    /** Coffres des gerants et leur solde, pour choisir ou verser un apport en especes. */
    @Transactional(readOnly = true)
    public List<SoldeCoffre> coffres() {
        return gerants().stream().map(g -> new SoldeCoffre((Long) g[0], (String) g[1], solde((Long) g[0]))).toList();
    }

    /**
     * Remises recues − depots en banque valides − depenses et paiements payes depuis le coffre
     * − versements aux associes engages (l'argent est depose a la banque des la saisie)
     * + apports de fonds verses dans le coffre.
     */
    public BigDecimal solde(Long gerantId) {
        return remises.recuParCoffre(gerantId).add(apports.entreDansCoffre(gerantId)).subtract(degagements.sortiParCoffre(gerantId))
                .subtract(depenses.sortiDuCoffre(gerantId)).subtract(reglementsFournisseurs.sortiDuCoffre(gerantId))
                .subtract(depotsAssocies.sortiDuCoffre(gerantId)).subtract(avancesFournisseurs.sortiDuCoffre(gerantId))
                .subtract(retraitsComptes.sortiDuCoffre(gerantId));
    }

    /** [id, nom] des gerants qui ont un coffre : ceux qui ont deja recu des remises, et les comptes GERANT actifs. */
    List<Object[]> gerants() {
        List<Object[]> liste = new ArrayList<>();
        Set<Long> vus = new HashSet<>();
        for (Object[] c : remises.coffres()) {
            if (vus.add((Long) c[0])) {
                liste.add(c);
            }
        }
        utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.isActif() && u.getRoles().contains(Role.GERANT) && !u.getRoles().contains(Role.ADMIN))
                .filter(u -> vus.add(u.getId()))
                .forEach(u -> liste.add(new Object[]{u.getId(), u.nomComplet()}));
        return liste;
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue()).replace(' ', ' ');
    }

    private static boolean estAdministrateur(UtilisateurPrincipal u) {
        return u.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
    }
}
