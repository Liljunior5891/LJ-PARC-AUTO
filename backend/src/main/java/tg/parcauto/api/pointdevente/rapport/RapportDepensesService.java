package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.POURCENT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports des depenses, et compte de resultat (benefice net).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportDepensesService {

    private final tg.parcauto.api.pointdevente.depense.DepensePdvRepository depenseRepository;
    private final tg.parcauto.api.pointdevente.depense.SyntheseDepensePdvService syntheseDepenses;
    private final tg.parcauto.api.pointdevente.vente.MargeVentes marges;

    Rapport depenses(java.time.LocalDate debut, java.time.LocalDate fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("DEPENSES", "Depenses", periode)
                .colonne("numero", "Depense", TEXTE)
                .colonne("date", "Date", DATE)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("libelle", "Libelle", TEXTE)
                .colonne("beneficiaire", "Beneficiaire", TEXTE)
                .colonne("mode", "Paiement", TEXTE)
                .colonne("caisse", "Caisse", TEXTE)
                .colonne("montant", "Montant", MONTANT)
                .colonne("auteur", "Saisie par", TEXTE)
                .colonne("statut", "Statut", TEXTE);
        BigDecimal total = BigDecimal.ZERO;
        long nombre = 0;
        for (var d : depenseRepository.periode(debut, fin)) {
            boolean valide = d.getStatut() == tg.parcauto.api.pointdevente.depense.DepensePdv.Statut.VALIDE;
            String beneficiaire = d.getBeneficiaire() != null ? d.getBeneficiaire()
                    : d.getFournisseur() != null ? d.getFournisseur().getNom() : null;
            r.ligne(d.getNumero(), d.getDateDepense(), d.getCategorie().getNom(), d.getLibelle(), beneficiaire,
                    d.getMode().getLibelle(), d.getSession() == null ? null : d.getSession().getCaisse().getNom(),
                    d.getMontant(), d.getAuteurNom(), valide ? "Valide" : "Annulee");
            if (valide) {
                total = total.add(d.getMontant());
                nombre++;
            }
        }
        return r.total("montant", total)
                .indicateur("Total des depenses", total, MONTANT)
                .indicateur("Depenses", nombre, NOMBRE)
                .construire();
    }

    Rapport depensesCategories(java.time.LocalDate debut, java.time.LocalDate fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("DEPENSES_CATEGORIES", "Depenses par categorie", periode)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("nombre", "Depenses", NOMBRE)
                .colonne("montant", "Montant", MONTANT)
                .colonne("part", "Part", POURCENT);
        var lignes = syntheseDepenses.parCategorie(debut, fin);
        BigDecimal total = lignes.stream().map(l -> l.total()).reduce(BigDecimal.ZERO, BigDecimal::add);
        long nombre = 0;
        for (var l : lignes) {
            r.ligne(l.categorie(), l.nombre(), l.total(), Rapport.taux(l.total(), total));
            nombre += l.nombre();
        }
        return r.total("nombre", nombre).total("montant", total)
                .indicateur("Total des depenses", total, MONTANT)
                .indicateur("Categories", lignes.size(), NOMBRE)
                .construire();
    }

    /**
     * Compte de resultat simplifie : chiffre d'affaires, cout d'achat des
     * produits vendus, marge brute, depenses par categorie, benefice net. Les
     * paiements aux fournisseurs n'y figurent pas : la marchandise compte deja
     * dans le cout des ventes, au moment ou elle est vendue.
     */
    Rapport resultat(Instant debut, Instant fin, ZoneId fuseau, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("RESULTAT", "Compte de resultat", periode)
                .colonne("poste", "Poste", TEXTE)
                .colonne("montant", "Montant", MONTANT)
                .colonne("part", "Part du chiffre d'affaires", POURCENT);
        var margeVentes = marges.marge(debut, fin);
        BigDecimal ca = margeVentes.chiffreAffaires();
        BigDecimal cout = margeVentes.coutAchats();
        BigDecimal marge = margeVentes.brute();
        r.ligne("Chiffre d'affaires", ca, Rapport.taux(ca, ca));
        r.ligne("Cout d'achat des produits vendus", cout.negate(), Rapport.taux(cout, ca));
        r.ligne("Marge brute", marge, Rapport.taux(marge, ca));
        var categories = syntheseDepenses.parCategorie(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau));
        BigDecimal depenses = BigDecimal.ZERO;
        for (var c : categories) {
            r.ligne("   Depense : " + c.categorie(), c.total().negate(), Rapport.taux(c.total(), ca));
            depenses = depenses.add(c.total());
        }
        r.ligne("Total des depenses", depenses.negate(), Rapport.taux(depenses, ca));
        BigDecimal net = marge.subtract(depenses);
        r.ligne("Benefice net", net, Rapport.taux(net, ca));
        return r.indicateur("Chiffre d'affaires", ca, MONTANT)
                .indicateur("Marge brute", marge, MONTANT)
                .indicateur("Depenses", depenses, MONTANT)
                .indicateur("Benefice net", net, MONTANT)
                .construire();
    }
}
