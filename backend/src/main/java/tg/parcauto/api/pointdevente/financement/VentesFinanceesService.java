package tg.parcauto.api.pointdevente.financement;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ventes d'une session de caisse, reparties entre les comptes de produits finances.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class VentesFinanceesService {

    private final CompteSpecialRepository comptes;
    private final PerimetreCompteRepository perimetres;
    private final FinanceurCompteRepository financeurs;
    private final MouvementsFinancesRepository mouvements;
    private final ArticleRepository articles;
    private final UtilisateurRepository utilisateurs;

    /** Ventes d'une session de caisse : total, part de chaque compte de produits finances, autres produits. */
    public record VentesSession(BigDecimal total, List<VentesCompte> comptes, BigDecimal autres) {
    }

    public record VentesCompte(Long compteId, String nom, List<CompteSpecialService.FinanceurDto> financeurs, BigDecimal montant) {
    }

    /**
     * Ventes validees d'une session reparties entre les comptes de produits finances,
     * chaque ligne au compte qui finançait le produit a l'heure de la vente. La remise
     * globale d'un ticket est repartie sur ses lignes, pour que la somme tombe sur le total.
     */
    @Transactional(readOnly = true)
    public VentesSession ventesDeSession(Long sessionId, boolean avecFinanceurs) {
        List<Object[]> lignes = mouvements.lignesDeSession(sessionId);
        // Seulement les produits vendus sur la session, et les noms des associes pour le seul gerant.
        Set<Long> vendus = lignes.stream().map(l -> (Long) l[0]).collect(Collectors.toSet());
        Map<Long, String> noms = !avecFinanceurs ? Map.of()
                : utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                        .collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
        CalculCompteSpecialService.Contexte ctx = new CalculCompteSpecialService.Contexte(perimetres.toutes(),
                articles.findAllById(vendus).stream().collect(Collectors.toMap(Article::getId, Function.identity())), noms);
        Map<Long, BigDecimal> sommeLignes = new HashMap<>();
        for (Object[] l : lignes) {
            sommeLignes.merge((Long) l[1], (BigDecimal) l[3], BigDecimal::add);
        }
        Map<Long, BigDecimal> parCompte = new LinkedHashMap<>();
        Map<Long, BigDecimal> totalTickets = new HashMap<>();
        BigDecimal autres = BigDecimal.ZERO;
        for (Object[] l : lignes) {
            Long venteId = (Long) l[1];
            BigDecimal ligne = (BigDecimal) l[3];
            BigDecimal ticket = l[4] == null ? BigDecimal.ZERO : (BigDecimal) l[4];
            totalTickets.put(venteId, ticket);
            BigDecimal somme = sommeLignes.get(venteId);
            BigDecimal montant = somme.signum() == 0 ? BigDecimal.ZERO : CalculCompte.prorata(ligne, ticket, somme);
            Long compte = CalculCompteSpecialService.compteDe(ctx, ctx.lignes(), (Long) l[0], (Instant) l[2]);
            if (compte == null) {
                autres = autres.add(montant);
            } else {
                parCompte.merge(compte, montant, BigDecimal::add);
            }
        }
        BigDecimal total = totalTickets.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Long, CompteSpecial> connus = comptes.findAllById(parCompte.keySet()).stream()
                .collect(Collectors.toMap(CompteSpecial::getId, Function.identity()));
        // Une seule requete pour les financeurs de tous les comptes vendus, et seulement pour le gerant.
        Map<Long, List<CompteSpecialService.FinanceurDto>> parCompteFinanceurs = !avecFinanceurs || parCompte.isEmpty() ? Map.of()
                : financeurs.findByCompteIdInOrderById(parCompte.keySet()).stream().collect(Collectors.groupingBy(
                        f -> f.getCompte().getId(), LinkedHashMap::new,
                        Collectors.mapping(f -> new CompteSpecialService.FinanceurDto(f.getAssocieId(), ctx.nom(f.getAssocieId()), f.getTauxFinancement()),
                                Collectors.toList())));
        List<VentesCompte> resultat = parCompte.entrySet().stream()
                .filter(e -> connus.containsKey(e.getKey()))
                .map(e -> new VentesCompte(e.getKey(), connus.get(e.getKey()).getNom(),
                        parCompteFinanceurs.getOrDefault(e.getKey(), List.of()),
                        CalculCompte.arrondi(e.getValue())))
                .sorted(Comparator.comparing(VentesCompte::montant).reversed())
                .toList();
        BigDecimal financees = resultat.stream().map(VentesCompte::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
        // Les arrondis retombent sur les autres produits : la somme affichee egale le total.
        return new VentesSession(CalculCompte.arrondi(total), resultat,
                CalculCompte.arrondi(total).subtract(financees).max(BigDecimal.ZERO));
    }
}
