package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.POURCENT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports des ventes : commandes, produits, categories, vendeurs, jours.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportVentesService {

    private final VenteRepository venteRepository;

    Rapport ventes(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES", "Commandes encaissees", periode)
                .colonne("numero", "Commande", TEXTE)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("vendeur", "Vendeur", TEXTE)
                .colonne("table", "Table", TEXTE)
                .colonne("client", "Client", TEXTE)
                .colonne("mode", "Paiement", TEXTE)
                .colonne("statut", "Statut", TEXTE)
                .colonne("brut", "Montant brut", MONTANT)
                .colonne("remise", "Remise", MONTANT)
                .colonne("total", "Total", MONTANT);
        BigDecimal ca = BigDecimal.ZERO;
        BigDecimal remises = BigDecimal.ZERO;
        long validees = 0;
        long annulees = 0;
        // Le brut d'une vente est deja net des remises par produit : la colonne Remise les reprend.
        java.util.Map<Long, BigDecimal> remisesLignes = new java.util.HashMap<>();
        venteRepository.remisesDesLignes(debut, fin).forEach(x -> remisesLignes.put((Long) x[0], (BigDecimal) x[1]));
        for (Vente v : venteRepository.periode(debut, fin, PageRequest.of(0, Rapport.LIGNES_MAX)).getContent()) {
            boolean annulee = v.getStatut() == Vente.Statut.ANNULEE;
            BigDecimal surProduits = remisesLignes.getOrDefault(v.getId(), BigDecimal.ZERO);
            BigDecimal remise = v.getRemise().add(surProduits);
            r.ligne(v.getNumero(), v.getDateVente(), v.getCaissierNom(), v.getTableNom(), v.getClientNom(),
                    v.getModePaiement().getLibelle(), annulee ? "Annulee" : "Encaissee",
                    v.getTotalBrut().add(surProduits), remise, v.getTotal());
            if (annulee) {
                annulees++;
            } else {
                validees++;
                ca = ca.add(v.getTotal());
                remises = remises.add(remise);
            }
        }
        return r.total("total", ca).total("remise", remises)
                .indicateur("Chiffre d'affaires", ca, MONTANT)
                .indicateur("Commandes encaissees", validees, NOMBRE)
                .indicateur("Panier moyen", validees == 0 ? BigDecimal.ZERO : ca.divide(BigDecimal.valueOf(validees), 0, RoundingMode.HALF_UP), MONTANT)
                .indicateur("Commandes annulees", annulees, NOMBRE)
                .construire();
    }

    Rapport ventesProduits(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES_PRODUITS", "Ventes par produit", periode)
                .colonne("code", "Code", TEXTE)
                .colonne("produit", "Produit", TEXTE)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("quantite", "Quantite vendue", NOMBRE)
                .colonne("ca", "Chiffre d'affaires", MONTANT)
                .colonne("cout", "Cout d'achat", MONTANT)
                .colonne("marge", "Marge", MONTANT)
                .colonne("taux", "Taux de marge", POURCENT);
        List<Object[]> lignes = venteRepository.ventesParProduit(debut, fin);
        BigDecimal[] t = cumulVentes(r, lignes, true);
        return totauxMarge(r, t).indicateur("Produits vendus", lignes.size(), NOMBRE).construire();
    }

    Rapport ventesCategories(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES_CATEGORIES", "Ventes par categorie", periode)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("quantite", "Quantite vendue", NOMBRE)
                .colonne("ca", "Chiffre d'affaires", MONTANT)
                .colonne("cout", "Cout d'achat", MONTANT)
                .colonne("marge", "Marge", MONTANT)
                .colonne("taux", "Taux de marge", POURCENT);
        BigDecimal[] t = cumulVentes(r, venteRepository.ventesCategoriesAvecCout(debut, fin), false);
        return totauxMarge(r, t).construire();
    }

    /** Lignes [libelles..., quantite, CA, cout] completees de la marge et du taux ; renvoie les cumuls. */
    private static BigDecimal[] cumulVentes(Rapport.Constructeur r, List<Object[]> lignes, boolean avecCode) {
        BigDecimal quantite = BigDecimal.ZERO;
        BigDecimal ca = BigDecimal.ZERO;
        BigDecimal cout = BigDecimal.ZERO;
        int texte = avecCode ? 3 : 1;
        for (Object[] l : lignes) {
            BigDecimal q = (BigDecimal) l[texte];
            BigDecimal c = (BigDecimal) l[texte + 1];
            BigDecimal k = (BigDecimal) l[texte + 2];
            BigDecimal m = c.subtract(k);
            Object[] valeurs = new Object[texte + 5];
            System.arraycopy(l, 0, valeurs, 0, texte);
            // La derniere colonne de texte est la categorie.
            if (valeurs[texte - 1] == null) {
                valeurs[texte - 1] = "Sans categorie";
            }
            valeurs[texte] = q;
            valeurs[texte + 1] = c;
            valeurs[texte + 2] = k;
            valeurs[texte + 3] = m;
            valeurs[texte + 4] = Rapport.taux(m, c);
            r.ligne(valeurs);
            quantite = quantite.add(q);
            ca = ca.add(c);
            cout = cout.add(k);
        }
        return new BigDecimal[]{quantite, ca, cout};
    }

    private static Rapport.Constructeur totauxMarge(Rapport.Constructeur r, BigDecimal[] t) {
        BigDecimal marge = t[1].subtract(t[2]);
        return r.total("quantite", t[0]).total("ca", t[1]).total("cout", t[2]).total("marge", marge)
                .total("taux", Rapport.taux(marge, t[1]))
                .indicateur("Chiffre d'affaires", t[1], MONTANT)
                .indicateur("Cout d'achat", t[2], MONTANT)
                .indicateur("Marge brute", marge, MONTANT)
                .indicateur("Taux de marge", Rapport.taux(marge, t[1]), POURCENT);
    }

    Rapport ventesVendeurs(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES_VENDEURS", "Ventes par vendeur", periode)
                .colonne("vendeur", "Vendeur", TEXTE)
                .colonne("commandes", "Commandes encaissees", NOMBRE)
                .colonne("ca", "Chiffre d'affaires", MONTANT)
                .colonne("panier", "Panier moyen", MONTANT)
                .colonne("annulees", "Commandes annulees", NOMBRE);
        long commandes = 0;
        BigDecimal ca = BigDecimal.ZERO;
        long annulees = 0;
        for (Object[] l : venteRepository.ventesParVendeur(debut, fin)) {
            long n = ((Number) l[1]).longValue();
            BigDecimal c = (BigDecimal) l[2];
            long a = ((Number) l[3]).longValue();
            r.ligne(l[0], n, c, n == 0 ? BigDecimal.ZERO : c.divide(BigDecimal.valueOf(n), 0, RoundingMode.HALF_UP), a);
            commandes += n;
            ca = ca.add(c);
            annulees += a;
        }
        return r.total("commandes", commandes).total("ca", ca).total("annulees", annulees)
                .indicateur("Chiffre d'affaires", ca, MONTANT)
                .indicateur("Commandes encaissees", commandes, NOMBRE)
                .indicateur("Commandes annulees", annulees, NOMBRE)
                .construire();
    }

    Rapport ventesJours(Instant debut, Instant fin, ZoneId fuseau, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES_JOURS", "Ventes par jour", periode)
                .colonne("jour", "Jour", DATE)
                .colonne("commandes", "Commandes", NOMBRE)
                .colonne("ca", "Chiffre d'affaires", MONTANT)
                .colonne("cout", "Cout d'achat", MONTANT)
                .colonne("marge", "Marge", MONTANT)
                .colonne("panier", "Panier moyen", MONTANT);
        Map<LocalDate, BigDecimal[]> jours = new TreeMap<>(Comparator.reverseOrder());
        for (Object[] t : venteRepository.ticketsAvecCout(debut, fin)) {
            LocalDate jour = ((Instant) t[0]).atZone(fuseau).toLocalDate();
            BigDecimal[] c = jours.computeIfAbsent(jour, j -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            c[0] = c[0].add(BigDecimal.ONE);
            c[1] = c[1].add((BigDecimal) t[1]);
            c[2] = c[2].add((BigDecimal) t[2]);
        }
        BigDecimal n = BigDecimal.ZERO;
        BigDecimal ca = BigDecimal.ZERO;
        BigDecimal cout = BigDecimal.ZERO;
        for (Map.Entry<LocalDate, BigDecimal[]> e : jours.entrySet()) {
            BigDecimal[] c = e.getValue();
            r.ligne(e.getKey(), c[0], c[1], c[2], c[1].subtract(c[2]), c[1].divide(c[0], 0, RoundingMode.HALF_UP));
            n = n.add(c[0]);
            ca = ca.add(c[1]);
            cout = cout.add(c[2]);
        }
        return r.total("commandes", n).total("ca", ca).total("cout", cout).total("marge", ca.subtract(cout))
                .indicateur("Chiffre d'affaires", ca, MONTANT)
                .indicateur("Jours avec ventes", jours.size(), NOMBRE)
                .indicateur("Moyenne par jour", jours.isEmpty() ? BigDecimal.ZERO : ca.divide(BigDecimal.valueOf(jours.size()), 0, RoundingMode.HALF_UP), MONTANT)
                .indicateur("Marge brute", ca.subtract(cout), MONTANT)
                .construire();
    }
}
