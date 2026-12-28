package tg.parcauto.api.pointdevente.tresorerie;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Compte de l'entreprise : versements recus et depenses payees par la banque.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteEntrepriseService {

    private static final Instant ORIGINE = Instant.parse("2000-01-01T00:00:00Z");

    private final RemiseCaisseRepository remises;
    private final DegagementCoffreRepository degagements;
    private final ReglagePdvService reglages;
    private final tg.parcauto.api.pointdevente.depense.DepensePdvRepository depenses;
    private final tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository reglementsFournisseurs;
    private final tg.parcauto.api.pointdevente.vente.VenteRepository ventes;
    private final tg.parcauto.api.pointdevente.materiaux.ReglementClientRepository reglementsClients;
    /** Le fonds de reserve est un compte separe : les apports directs de l'entreprise quittent son compte. */
    private final tg.parcauto.api.pointdevente.reserve.FondsReserveService fondsReserve;
    /** Versements aux associes : ils sortent du coffre du gerant ou du compte de l'entreprise. */
    private final tg.parcauto.api.pointdevente.associe.DepotAssocieRepository depotsAssocies;
    /** Retraits de capital des financeurs des produits finances (comptes speciaux). */
    private final tg.parcauto.api.pointdevente.financement.RetraitCompteRepository retraitsComptes;
    /** Depots des clients par mobile money ou carte, et remboursements de depot par la banque. */
    private final tg.parcauto.api.pointdevente.materiaux.DepotClientRepository depotsClients;
    /** Avances versees aux fournisseurs (coffre, banque) et remboursements d'avance (banque). */
    private final tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository avancesFournisseurs;
    /** Apports de fonds des associes : ils entrent a la banque ou dans le coffre d'un gerant. */
    private final tg.parcauto.api.pointdevente.apport.ApportPdvRepository apports;
    private final CoffreService soldesCoffre;

    public record CompteEntreprise(BigDecimal solde, BigDecimal parDegagements, BigDecimal parRemisesDirectes,
                                   BigDecimal ventesElectroniques, BigDecimal sortiesBanque,
                                   List<CoffreService.SoldeCoffre> coffres, List<MouvementsCoffreService.MouvementCoffre> entrees,
                                   /** Apports directs de l'entreprise au fonds de reserve. */
                                   BigDecimal versFondsReserve,
                                   /** Versements aux associes payes par le compte de l'entreprise. */
                                   BigDecimal versAssocies,
                                   /** Apports de fonds verses a la banque. */
                                   BigDecimal parApports) {
    }

    /** Ce qui est arrive sur le compte de l'entreprise, et ce qui dort encore dans les coffres. */
    @Transactional(readOnly = true)
    public CompteEntreprise compteEntreprise() {
        reglages.exigerCircuit();
        BigDecimal parDegagements = degagements.totalValide();
        BigDecimal parRemises = remises.totalVerseEntreprise();
        List<MouvementsCoffreService.MouvementCoffre> entrees = new ArrayList<>();
        for (DegagementCoffre d : degagements.findByStatutOrderByTraiteLeDesc(DegagementCoffre.Statut.VALIDE,
                PageRequest.of(0, 100))) {
            entrees.add(new MouvementsCoffreService.MouvementCoffre(d.getTraiteLe(), d.getNumero(), "Depot en banque du coffre de " + d.getGerantNom()
                    + (d.getReferenceDepot() == null ? "" : " (" + d.getReferenceDepot() + ")"), d.getMontantValide(), null));
        }
        for (RemiseCaisse r : remises.verseesEntreprise(PageRequest.of(0, 100))) {
            entrees.add(new MouvementsCoffreService.MouvementCoffre(r.getTraiteeLe(), r.getNumero(), "Remise de " + r.getCaissierNom()
                    + " (" + r.getSession().getCaisse().getNom() + ")", r.getMontantValide(), null));
        }
        BigDecimal electroniques = BigDecimal.ZERO;
        for (Object[] v : ventes.encaissements(ORIGINE, Instant.now().plusSeconds(60))) {
            if (electronique(v[4])) {
                electroniques = electroniques.add((BigDecimal) v[5]);
            }
        }
        for (Object[] r : reglementsClients.journal(ORIGINE, Instant.now().plusSeconds(60))) {
            if (electronique(r[4])) {
                electroniques = electroniques.add((BigDecimal) r[5]);
            }
        }
        for (Object[] r : depotsClients.journalDepots(ORIGINE, Instant.now().plusSeconds(60))) {
            if (electronique(r[4])) {
                electroniques = electroniques.add((BigDecimal) r[5]);
            }
        }
        BigDecimal sorties = BigDecimal.ZERO;
        java.time.LocalDate aujourdhui = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lome"));
        for (var dp : depenses.payeesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, aujourdhui)) {
            sorties = sorties.add(dp.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(dp.getDateDepense().atStartOfDay(java.time.ZoneId.of("Africa/Lome")).toInstant(),
                    dp.getNumero(), "Depense : " + dp.getCategorie().getNom() + " - " + dp.getLibelle(), null, dp.getMontant()));
        }
        for (var rf : reglementsFournisseurs.payesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, aujourdhui)) {
            sorties = sorties.add(rf.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(rf.getDateReglement().atStartOfDay(java.time.ZoneId.of("Africa/Lome")).toInstant(),
                    rf.getNumero(), "Paiement " + rf.getFournisseur().getNom() + " (" + rf.getCommande().getNumero() + ")",
                    null, rf.getMontant()));
        }
        BigDecimal rembAvances = BigDecimal.ZERO;
        for (var a : avancesFournisseurs.validesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, aujourdhui)) {
            Instant quand = a.getDateOperation().atStartOfDay(java.time.ZoneId.of("Africa/Lome")).toInstant();
            if (a.getType() == tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseur.Type.AVANCE) {
                sorties = sorties.add(a.getMontant());
                entrees.add(new MouvementsCoffreService.MouvementCoffre(quand, a.getNumero(), "Avance au fournisseur " + a.getFournisseur().getNom(),
                        null, a.getMontant()));
            } else {
                rembAvances = rembAvances.add(a.getMontant());
                entrees.add(new MouvementsCoffreService.MouvementCoffre(quand, a.getNumero(), "Avance rendue par " + a.getFournisseur().getNom(),
                        a.getMontant(), null));
            }
        }
        for (var d : depotsClients.remboursementsBanque(Instant.now().plusSeconds(60))) {
            sorties = sorties.add(d.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(d.getTraiteLe(), d.getNumero(), "Remboursement du depot de "
                    + d.getClient().getNom(), null, d.getMontant()));
        }
        BigDecimal versFonds = BigDecimal.ZERO;
        for (var a : fondsReserve.apportsEntreprise()) {
            versFonds = versFonds.add(a.montant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(a.date(), a.numero(), a.ecriture(), null, a.montant()));
        }
        BigDecimal versAssocies = BigDecimal.ZERO;
        for (var d : depotsAssocies.engagesPar(tg.parcauto.api.pointdevente.associe.DepotAssocie.Source.BANQUE)) {
            versAssocies = versAssocies.add(d.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(d.getSoumisLe(), d.getNumero(), MouvementsCoffreService.libelleVersement(d), null, d.getMontant()));
        }
        for (var r : retraitsComptes.versesPar(tg.parcauto.api.pointdevente.financement.RetraitCompte.Source.BANQUE)) {
            versAssocies = versAssocies.add(r.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(r.instantVersement(), r.getNumero(), r.libelleTresorerie(), null, r.getMontant()));
        }
        BigDecimal parApports = BigDecimal.ZERO;
        for (var a : apports.valides(tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.BANQUE)) {
            parApports = parApports.add(a.getMontant());
            entrees.add(new MouvementsCoffreService.MouvementCoffre(a.getDateApport().atTime(12, 0).atZone(java.time.ZoneId.of("Africa/Lome")).toInstant(),
                    a.getNumero(), a.libelle(), a.getMontant(), null));
        }
        entrees.sort(Comparator.comparing(MouvementsCoffreService.MouvementCoffre::date).reversed());
        List<CoffreService.SoldeCoffre> coffres = soldesCoffre.gerants().stream()
                .map(g -> new CoffreService.SoldeCoffre((Long) g[0], (String) g[1], soldesCoffre.solde((Long) g[0])))
                .sorted(Comparator.comparing(CoffreService.SoldeCoffre::solde).reversed())
                .toList();
        return new CompteEntreprise(parDegagements.add(parRemises).add(electroniques).add(rembAvances).add(parApports)
                .subtract(sorties).subtract(versFonds).subtract(versAssocies), parDegagements, parRemises, electroniques,
                sorties, coffres, entrees.size() > 150 ? entrees.subList(0, 150) : entrees, versFonds, versAssocies, parApports);
    }

    private static boolean electronique(Object mode) {
        return mode == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.MOBILE_MONEY
                || mode == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.CARTE;
    }
}
