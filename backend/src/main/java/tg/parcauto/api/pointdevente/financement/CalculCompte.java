package tg.parcauto.api.pointdevente.financement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Regles de calcul des comptes speciaux, sans acces a la base : a quel compte
 * appartient un produit a une date, quand le cout d'une vente revient au compte,
 * et quelle part du capital revient a chaque financeur.
 */
public final class CalculCompte {

    static final BigDecimal CENT = BigDecimal.valueOf(100);

    private CalculCompte() {
    }

    /**
     * Compte qui finançait le produit a cet instant : sa ligne directe d'abord,
     * a defaut celle de sa categorie ; nul si aucun.
     */
    static Long compteDe(Collection<PerimetreCompte> lignes, Long articleId, Long categorieId, Instant instant) {
        Long parCategorie = null;
        for (PerimetreCompte p : lignes) {
            if (!p.couvre(instant)) {
                continue;
            }
            if (p.getArticle() != null && p.getArticle().getId().equals(articleId)) {
                return p.getCompte().getId();
            }
            if (p.getCategorie() != null && categorieId != null && p.getCategorie().getId().equals(categorieId)) {
                parCategorie = p.getCompte().getId();
            }
        }
        return parCategorie;
    }

    /** Une ligne de vente d'un produit du compte : son cout d'achat et le ticket qui la porte. */
    record LigneVendue(Long venteId, String numero, Instant dateVente, BigDecimal cout, BigDecimal totalVente,
                       BigDecimal resteDu) {
    }

    record Reglement(Long venteId, Instant date, BigDecimal montant) {
    }

    /** Cout revenu au compte a une date : l'encaissement (ou le reglement) d'une vente. */
    record CoutEncaisse(Instant date, Long venteId, String numero, BigDecimal montant, boolean reglement) {
    }

    /**
     * Le cout d'achat d'une vente revient au compte au fur et a mesure qu'elle est
     * payee : la part payee au comptant a la date de la vente, puis chaque reglement
     * a sa date, au prorata du total du ticket. Une vente a credit non reglee ne
     * rend rien tant que le client n'a pas paye.
     */
    static List<CoutEncaisse> coutsEncaisses(List<LigneVendue> lignes, List<Reglement> reglements) {
        Map<Long, BigDecimal> coutParVente = new HashMap<>();
        Map<Long, LigneVendue> ventes = new HashMap<>();
        for (LigneVendue l : lignes) {
            coutParVente.merge(l.venteId(), l.cout(), BigDecimal::add);
            ventes.putIfAbsent(l.venteId(), l);
        }
        Map<Long, List<Reglement>> parVente = new HashMap<>();
        for (Reglement r : reglements) {
            if (ventes.containsKey(r.venteId())) {
                parVente.computeIfAbsent(r.venteId(), k -> new ArrayList<>()).add(r);
            }
        }
        List<CoutEncaisse> resultat = new ArrayList<>();
        for (Map.Entry<Long, LigneVendue> e : ventes.entrySet()) {
            LigneVendue v = e.getValue();
            BigDecimal cout = coutParVente.get(e.getKey());
            if (cout.signum() == 0) {
                continue;
            }
            BigDecimal total = v.totalVente() == null ? BigDecimal.ZERO : v.totalVente();
            if (total.signum() <= 0) {
                resultat.add(new CoutEncaisse(v.dateVente(), v.venteId(), v.numero(), arrondi(cout), false));
                continue;
            }
            List<Reglement> regles = parVente.getOrDefault(e.getKey(), List.of());
            BigDecimal reglementsTotal = regles.stream().map(Reglement::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal resteDu = v.resteDu() == null ? BigDecimal.ZERO : v.resteDu().max(BigDecimal.ZERO);
            // Paye a la vente = total - (reste du + ce qui a ete regle depuis).
            BigDecimal auComptant = total.subtract(resteDu).subtract(reglementsTotal).max(BigDecimal.ZERO);
            BigDecimal rendu = BigDecimal.ZERO;
            if (auComptant.signum() > 0) {
                BigDecimal m = prorata(cout, auComptant, total);
                rendu = rendu.add(m);
                resultat.add(new CoutEncaisse(v.dateVente(), v.venteId(), v.numero(), m, false));
            }
            for (Reglement r : regles) {
                // Jamais plus que le cout de la vente, meme si les montants s'arrondissent mal.
                BigDecimal m = prorata(cout, r.montant(), total).min(arrondi(cout).subtract(rendu).max(BigDecimal.ZERO));
                if (m.signum() > 0) {
                    rendu = rendu.add(m);
                    resultat.add(new CoutEncaisse(r.date(), v.venteId(), v.numero(), m, true));
                }
            }
        }
        resultat.sort((a, b) -> a.date().compareTo(b.date()));
        return resultat;
    }

    /**
     * Part du capital de chaque financeur, ce qu'il a apporte (net de ses retraits)
     * et l'ecart avec son taux. {@code avoir} = part du capital + ecart : ce qui lui
     * revient vraiment, la limite de ses retraits et ce qu'on lui verse a son depart.
     */
    public record Part(Long associeId, String nom, BigDecimal tauxFinancement, BigDecimal apporte, BigDecimal attendu,
                BigDecimal ecart, BigDecimal partCapital, BigDecimal avoir) {
    }

    /**
     * Le taux fait foi : chacun a droit a son taux du capital (solde + stock), et
     * devrait avoir apporte son taux du total apporte. L'ecart (positif : il a
     * avance plus que sa part ; negatif : il lui reste a apporter) est affiche,
     * jamais corrige d'office. L'entreprise prend le taux restant.
     *
     * @param taux    taux de financement de chaque associe (ordre conserve)
     * @param noms    nom de chaque associe
     * @param apports ce que chacun a apporte ; cle nulle = l'entreprise
     */
    static List<Part> parts(Map<Long, BigDecimal> taux, Map<Long, String> noms, Map<Long, BigDecimal> apports,
                            BigDecimal capital) {
        BigDecimal totalApporte = apports.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tauxAssocies = taux.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Part> parts = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> t : taux.entrySet()) {
            parts.add(part(t.getKey(), noms.get(t.getKey()), t.getValue(),
                    apports.getOrDefault(t.getKey(), BigDecimal.ZERO), totalApporte, capital));
        }
        BigDecimal tauxEntreprise = CENT.subtract(tauxAssocies);
        BigDecimal apportEntreprise = apports.getOrDefault(null, BigDecimal.ZERO);
        if (tauxEntreprise.signum() > 0 || apportEntreprise.signum() != 0) {
            parts.add(part(null, "Entreprise", tauxEntreprise, apportEntreprise, totalApporte, capital));
        }
        return parts;
    }

    private static Part part(Long id, String nom, BigDecimal taux, BigDecimal apporte, BigDecimal totalApporte,
                             BigDecimal capital) {
        BigDecimal attendu = totalApporte.multiply(taux).divide(CENT, 2, RoundingMode.HALF_UP);
        BigDecimal ecart = arrondi(apporte).subtract(attendu);
        BigDecimal partCapital = capital.multiply(taux).divide(CENT, 2, RoundingMode.HALF_UP);
        return new Part(id, nom, taux, arrondi(apporte), attendu, ecart, partCapital, partCapital.add(ecart));
    }

    static BigDecimal prorata(BigDecimal montant, BigDecimal part, BigDecimal total) {
        return montant.multiply(part).divide(total, 2, RoundingMode.HALF_UP);
    }

    static BigDecimal arrondi(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
