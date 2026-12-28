package tg.parcauto.api.pointdevente.tresorerie;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Coffre d'un gerant en detail : ce qui y entre, ce qui en sort et le degagement en attente.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class MouvementsCoffreService {

    private final RemiseCaisseRepository remises;
    private final DegagementCoffreRepository degagements;
    private final ReglagePdvService reglages;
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
    private final CoffreService soldesCoffre;
    private final DegagementCoffreService degagementsCoffre;

    public record MouvementCoffre(Instant date, String piece, String libelle, BigDecimal entree, BigDecimal sortie) {
    }

    public record Coffre(Long gerantId, String gerantNom, BigDecimal solde, DegagementCoffreService.DegagementDto degagementEnAttente,
                         List<MouvementCoffre> mouvements) {
    }

    @Transactional(readOnly = true)
    public Coffre coffre(UtilisateurPrincipal gerant) {
        reglages.exigerCircuit();
        return coffreDe(gerant.getId(), gerant.getNomComplet());
    }

    private Coffre coffreDe(Long gerantId, String nom) {
        List<MouvementCoffre> mouvements = new ArrayList<>();
        for (RemiseCaisse r : remises.recuesParCoffre(gerantId, PageRequest.of(0, 100))) {
            mouvements.add(new MouvementCoffre(r.getTraiteeLe(), r.getNumero(), "Remise de " + r.getCaissierNom()
                    + " (" + r.getSession().getCaisse().getNom() + ")", r.getMontantValide(), null));
        }
        for (DegagementCoffre d : degagements.findByGerantIdOrderByEnvoyeLeDesc(gerantId, PageRequest.of(0, 100))) {
            if (d.getStatut() == DegagementCoffre.Statut.VALIDE) {
                mouvements.add(new MouvementCoffre(d.getTraiteLe(), d.getNumero(),
                        "Depot en banque" + (d.getReferenceDepot() == null ? "" : " (" + d.getReferenceDepot() + ")")
                                + ", valide par " + d.getTraiteParNom(), null, d.getMontantValide()));
            }
        }
        java.time.ZoneId zone = java.time.ZoneId.of("Africa/Lome");
        java.time.LocalDate aujourdhui = java.time.LocalDate.now(zone);
        for (var dp : depenses.payeesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.COFFRE, aujourdhui)) {
            if (gerantId.equals(dp.getCoffreId())) {
                mouvements.add(new MouvementCoffre(dp.getCreeLe() != null ? dp.getCreeLe() : dp.getDateDepense().atStartOfDay(zone).toInstant(),
                        dp.getNumero(), "Depense : " + dp.getCategorie().getNom() + " - " + dp.getLibelle(), null, dp.getMontant()));
            }
        }
        for (var rf : reglementsFournisseurs.payesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.COFFRE, aujourdhui)) {
            if (gerantId.equals(rf.getCoffreId())) {
                mouvements.add(new MouvementCoffre(rf.getCreeLe() != null ? rf.getCreeLe() : rf.getDateReglement().atStartOfDay(zone).toInstant(),
                        rf.getNumero(), "Paiement " + rf.getFournisseur().getNom(), null, rf.getMontant()));
            }
        }
        for (var a : avancesFournisseurs.validesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.COFFRE, aujourdhui)) {
            if (gerantId.equals(a.getCoffreId())) {
                mouvements.add(new MouvementCoffre(a.getCreeLe() != null ? a.getCreeLe() : a.getDateOperation().atStartOfDay(zone).toInstant(),
                        a.getNumero(), "Avance au fournisseur " + a.getFournisseur().getNom(), null, a.getMontant()));
            }
        }
        for (var d : depotsAssocies.engagesPar(tg.parcauto.api.pointdevente.associe.DepotAssocie.Source.COFFRE)) {
            if (gerantId.equals(d.getCoffreId())) {
                mouvements.add(new MouvementCoffre(d.getSoumisLe(), d.getNumero(), libelleVersement(d), null, d.getMontant()));
            }
        }
        for (var r : retraitsComptes.versesPar(tg.parcauto.api.pointdevente.financement.RetraitCompte.Source.COFFRE)) {
            if (gerantId.equals(r.getCoffreId())) {
                mouvements.add(new MouvementCoffre(r.instantVersement(), r.getNumero(), r.libelleTresorerie(), null, r.getMontant()));
            }
        }
        for (var a : apports.valides(tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.COFFRE)) {
            if (gerantId.equals(a.getCoffreId())) {
                mouvements.add(new MouvementCoffre(a.getEnregistreLe(), a.getNumero(), a.libelle(), a.getMontant(), null));
            }
        }
        mouvements.sort(Comparator.comparing(MouvementCoffre::date).reversed());
        return new Coffre(gerantId, nom, soldesCoffre.solde(gerantId),
                degagements.findFirstByGerantIdAndStatut(gerantId, DegagementCoffre.Statut.EN_ATTENTE).map(degagementsCoffre::degagementDto)
                        .orElse(null),
                mouvements);
    }

    /** Libelle d'un versement a un associe, dans le coffre comme sur le compte de l'entreprise. */
    public static String libelleVersement(tg.parcauto.api.pointdevente.associe.DepotAssocie d) {
        String etat = switch (d.getStatut()) {
            case EN_ATTENTE -> " (attend la validation de l'associe)";
            case REFUSE -> " (refuse par l'associe, a corriger)";
            default -> "";
        };
        return "Versement a " + d.getAssocieNom() + (d.getPeriode() == null ? "" : " - " + d.getPeriode())
                + " - bordereau " + d.getReference() + etat;
    }
}
