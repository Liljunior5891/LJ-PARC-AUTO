package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Rapports du point de vente : la liste proposee a l'etablissement, et l'aiguillage vers
 * la classe qui calcule chacun. Chaque rapport porte sur la periode demandee, decoupee dans
 * le fuseau du poste qui consulte.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportPdvService {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final tg.parcauto.api.pointdevente.reserve.FondsReserveService fondsReserve;
    private final tg.parcauto.api.pointdevente.reglage.ReglagePdvService reglagesPdv;
    private final RapportAchatsService rapportsAchats;
    private final RapportDepensesService rapportsDepenses;
    private final RapportProduitsFinancesService rapportsProduitsFinances;
    private final RapportRestaurantService rapportsRestaurant;
    private final RapportStockService rapportsStock;
    private final RapportTresorerieService rapportsTresorerie;
    private final RapportVentesService rapportsVentes;

    public record Catalogue(String type, String libelle, String famille, boolean periode, boolean parArticle,
                            boolean parEcran, boolean parFournisseur) {
    }

    /** Rapports proposes a l'etablissement ; les commandes de table seulement en restauration. */
    public List<Catalogue> catalogue() {
        boolean restauration = rapportsRestaurant.restauration();
        return java.util.Arrays.stream(TypeRapport.values())
                .filter(t -> !t.isRestauration() || restauration)
                // Le journal du fonds n'apparait qu'une fois le fonds de reserve active (au moins une fois).
                .filter(t -> t != TypeRapport.JOURNAL_FONDS_RESERVE || fondsReserve.aExiste())
                // Les produits finances n'apparaissent qu'avec l'option des associes.
                .filter(t -> !t.isProduitsFinances() || reglagesPdv.lire().associesActif())
                .map(t -> new Catalogue(t.name(), t.getLibelle(), t.getFamille(), t.isPeriode(), t.isParArticle(),
                        t.isParEcran(), t.isParFournisseur()))
                .toList();
    }

    /**
     * {@code article} : le produit de la fiche de stock ; {@code ecran} : l'ecran de preparation des
     * rapports de production ; {@code fournisseur} : filtre facultatif des rapports d'achat.
     * Les autres rapports les ignorent.
     */
    public Rapport calculer(TypeRapport type, Instant debut, Instant fin, ZoneId fuseau, Long article, Long ecran,
                            Long fournisseur) {
        String periode = type.isPeriode()
                ? "Du " + JOUR.format(debut.atZone(fuseau)) + " au " + JOUR.format(fin.minusSeconds(1).atZone(fuseau))
                : "Au " + JOUR.format(Instant.now().atZone(fuseau));
        return switch (type) {
            case VENTES -> rapportsVentes.ventes(debut, fin, periode);
            case VENTES_PRODUITS -> rapportsVentes.ventesProduits(debut, fin, periode);
            case VENTES_CATEGORIES -> rapportsVentes.ventesCategories(debut, fin, periode);
            case VENTES_VENDEURS -> rapportsVentes.ventesVendeurs(debut, fin, periode);
            case VENTES_JOURS -> rapportsVentes.ventesJours(debut, fin, fuseau, periode);
            case PRODUITS -> rapportsStock.produits(periode);
            case CATEGORIES -> rapportsStock.categories(periode);
            case STOCK -> rapportsStock.stock(periode);
            case FICHE_STOCK -> rapportsStock.ficheStock(article, debut, fin, periode);
            case MOUVEMENTS -> rapportsStock.mouvements(debut, fin, periode);
            case COMMANDES_FOURNISSEURS -> rapportsAchats.commandesFournisseurs(debut, fin, fuseau, rapportsAchats.avecFournisseur(periode, fournisseur), fournisseur);
            case CAISSES -> rapportsTresorerie.caisses(debut, fin, periode);
            case VENTES_ASSOCIES -> rapportsProduitsFinances.ventesAssocies(debut, fin, fuseau, periode);
            case COMPTES_SPECIAUX -> rapportsProduitsFinances.comptesSpeciaux(periode);
            case FINANCEURS -> rapportsProduitsFinances.financeurs(periode);
            case RELEVE_COMPTES_SPECIAUX -> rapportsProduitsFinances.releveComptesSpeciaux(debut, fin, periode);
            case RETRAITS_FINANCEURS -> rapportsProduitsFinances.retraitsFinanceurs(debut, fin, periode);
            case DETTES_FOURNISSEURS -> rapportsAchats.dettesFournisseurs(rapportsAchats.avecFournisseur(periode, fournisseur), fournisseur);
            case REGLEMENTS_FOURNISSEURS -> rapportsAchats.reglementsFournisseurs(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau),
                    rapportsAchats.avecFournisseur(periode, fournisseur), fournisseur);
            case JOURNAL_CAISSE -> rapportsTresorerie.journalCaisse(debut, fin, periode);
            case JOURNAL_BANQUE -> rapportsTresorerie.journalBanque(debut, fin, fuseau, periode);
            case JOURNAL_FONDS_RESERVE -> rapportsTresorerie.journalFondsReserve(debut, fin, fuseau, periode);
            case APPORTS -> rapportsTresorerie.apports(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau), periode);
            case DEPENSES -> rapportsDepenses.depenses(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau), periode);
            case DEPENSES_CATEGORIES -> rapportsDepenses.depensesCategories(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau), periode);
            case RESULTAT -> rapportsDepenses.resultat(debut, fin, fuseau, periode);
            case COMMANDES_TABLE -> {
                rapportsRestaurant.exigerRestauration();
                yield rapportsRestaurant.commandesTable(debut, fin, periode);
            }
            case PREPARATION_BONS -> {
                rapportsRestaurant.exigerRestauration();
                yield rapportsRestaurant.bonsEcran(rapportsRestaurant.ecran(ecran), debut, fin, periode);
            }
            case INGREDIENTS -> {
                rapportsRestaurant.exigerRestauration();
                yield rapportsRestaurant.ingredients(debut, fin, periode);
            }
            case PREPARATION_PRODUITS -> {
                rapportsRestaurant.exigerRestauration();
                yield rapportsRestaurant.produitsEcran(rapportsRestaurant.ecran(ecran), debut, fin, periode);
            }
        };
    }
}
