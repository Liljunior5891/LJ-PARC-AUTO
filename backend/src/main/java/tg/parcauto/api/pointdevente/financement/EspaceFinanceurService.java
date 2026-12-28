package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ce que l'associe connecte voit de ses comptes : sa part, ses produits, ses retraits.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EspaceFinanceurService {

    private final FinanceurCompteRepository financeurs;
    private final MouvementsFinancesRepository mouvements;
    private final ReglagePdvService reglages;
    private final CalculCompteSpecialService calculs;
    private final CompteSpecialService comptesSpeciaux;
    private final RetraitCompteService retraitsComptes;

    /** Un compte vu par l'un de ses financeurs : sa part, ses produits, ses retraits. */
    public record MonCompte(CompteSpecialService.Resume compte, List<CompteSpecialService.PerimetreDto> perimetre, CalculCompte.Part maPart,
                            BigDecimal maximumRetrait, List<ProduitFinance> produits, List<CommandeEnCours> commandes,
                            List<CalculCompteSpecialService.Mouvement> releve, List<CompteSpecialService.RetraitDto> mesRetraits, boolean demandeEnAttente) {
    }

    /** Un produit du compte sur la periode : stock actuel, ventes, cout, marge brute et pertes. */
    public record ProduitFinance(Long articleId, String nom, String categorie, String unite, BigDecimal stock,
                                 BigDecimal valeurStock, BigDecimal quantiteVendue, BigDecimal ventes,
                                 BigDecimal coutVentes, BigDecimal marge, BigDecimal pertes) {
    }

    public record CommandeEnCours(String numero, String article, BigDecimal resteARecevoir) {
    }

    /** Demande faite par l'associe lui-meme. */
    public record MaDemande(@NotNull RetraitCompte.Type type, @Positive BigDecimal montant, @Size(max = 500) String motif) {
    }

    /** Comptes que l'associe connecte finance, avec sa part. */
    @Transactional(readOnly = true)
    public List<MonCompte> mesComptes(UtilisateurPrincipal moi, Instant debut, Instant fin) {
        reglages.exigerAssocies();
        return financeurs.findByAssocieId(moi.getId()).stream()
                .map(f -> monCompte(f.getCompte().getId(), debut, fin, moi))
                .sorted(Comparator.comparing(m -> m.compte().nom(), String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /**
     * Un compte vu par son financeur : les chiffres du compte, sa propre part (pas
     * celle des autres), ses produits sur la periode, les commandes en attente, le
     * releve (les autres financeurs n'y sont pas nommes) et ses retraits.
     */
    @Transactional(readOnly = true)
    public MonCompte monCompte(Long id, Instant debut, Instant fin, UtilisateurPrincipal moi) {
        reglages.exigerAssocies();
        if (financeurs.findByCompteIdOrderById(id).stream().noneMatch(f -> f.getAssocieId().equals(moi.getId()))) {
            throw new BusinessException("Vous ne financez pas ce compte");
        }
        CompteSpecialService.Detail d = comptesSpeciaux.detail(id);
        CalculCompte.Part maPart = d.parts().stream().filter(p -> moi.getId().equals(p.associeId())).findFirst().orElseThrow();
        String monNom = maPart.nom();
        List<CalculCompteSpecialService.Mouvement> releve = d.releve().stream().map(m -> m.financeur() == null || m.financeur().equals(monNom)
                || m.financeur().equals("Entreprise") ? m
                : new CalculCompteSpecialService.Mouvement(m.date(), m.type(), m.libelle().replace(m.financeur(), "autre financeur"), m.reference(),
                "Autre financeur", m.credit(), m.debit(), m.solde(), null, m.annule())).toList();
        List<CompteSpecialService.RetraitDto> mesRetraits = d.retraits().stream().filter(r -> r.associeId().equals(moi.getId())).toList();

        // Produits couverts aujourd'hui par le compte.
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        Set<Long> ids = CalculCompteSpecialService.articlesCouverts(id, ctx.lignes(), ctx.catalogue().values(), Instant.now());
        List<ProduitFinance> produits = new ArrayList<>();
        List<CommandeEnCours> commandes = new ArrayList<>();
        if (!ids.isEmpty()) {
            Map<Long, BigDecimal> valeurs = new HashMap<>();
            mouvements.valeurStock(ids).forEach(v -> valeurs.put((Long) v[0], (BigDecimal) v[1]));
            Map<Long, Object[]> ventes = new HashMap<>();
            mouvements.ventesParArticle(ids, debut, fin).forEach(v -> ventes.put((Long) v[0], v));
            Map<Long, BigDecimal> pertes = new HashMap<>();
            mouvements.pertesParArticle(debut, fin).forEach(v -> pertes.merge((Long) v[0], (BigDecimal) v[1], BigDecimal::add));
            mouvements.surplusParArticle(debut, fin).forEach(v -> pertes.merge((Long) v[0], ((BigDecimal) v[1]).negate(), BigDecimal::add));
            for (Long a : ids) {
                Article article = ctx.catalogue().get(a);
                Object[] v = ventes.get(a);
                BigDecimal quantite = v == null ? BigDecimal.ZERO : (BigDecimal) v[1];
                BigDecimal ca = v == null ? BigDecimal.ZERO : CalculCompte.arrondi((BigDecimal) v[2]);
                BigDecimal cout = v == null ? BigDecimal.ZERO : CalculCompte.arrondi((BigDecimal) v[3]);
                produits.add(new ProduitFinance(a, article.getNom(),
                        article.getCategorie() == null ? null : article.getCategorie().getNom(), article.getUnite(),
                        article.getStockActuel(), CalculCompte.arrondi(valeurs.getOrDefault(a, BigDecimal.ZERO)),
                        quantite, ca, cout, ca.subtract(cout),
                        CalculCompte.arrondi(pertes.getOrDefault(a, BigDecimal.ZERO))));
            }
            produits.sort(Comparator.comparing(ProduitFinance::ventes).reversed()
                    .thenComparing(ProduitFinance::nom, String.CASE_INSENSITIVE_ORDER));
            for (Object[] c : mouvements.commandesEnCours(ids)) {
                Article article = ctx.catalogue().get((Long) c[0]);
                commandes.add(new CommandeEnCours((String) c[1], article == null ? "Produit" : article.getNom(),
                        CalculCompte.arrondi((BigDecimal) c[2])));
            }
        }
        RetraitCompteService.Limite limite = retraitsComptes.limite(comptesSpeciaux.charger(id), moi.getId());
        CompteSpecialService.Resume resume = d.compte();
        CompteSpecialService.Resume moiSeul = new CompteSpecialService.Resume(resume.id(), resume.nom(), resume.note(), resume.ouvertLe(), resume.actif(),
                resume.financeurs().stream().filter(f -> moi.getId().equals(f.associeId())).toList(),
                resume.produits(), resume.categories(), resume.situation());
        return new MonCompte(moiSeul, d.perimetre(), maPart, limite.maximum(), produits, commandes, releve,
                mesRetraits, mesRetraits.stream().anyMatch(r -> r.statut() == RetraitCompte.Statut.DEMANDE));
    }

    /** L'associe demande lui-meme un retrait ou son depart ; l'administrateur valide. */
    public CompteSpecialService.RetraitDto demanderMonRetrait(Long id, MaDemande r, UtilisateurPrincipal moi) {
        return retraitsComptes.demanderRetrait(id, new RetraitCompteService.RetraitRequete(moi.getId(), r.type(), r.montant(), r.motif()), moi);
    }

    /** L'associe annule sa propre demande, tant que l'administrateur ne l'a pas traitee. */
    public CompteSpecialService.RetraitDto annulerMaDemande(Long retraitId, String motif, UtilisateurPrincipal moi) {
        RetraitCompte r = retraitsComptes.chargerRetrait(retraitId);
        if (!r.getAssocieId().equals(moi.getId())) {
            throw new BusinessException("Cette demande n'est pas la votre");
        }
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " a deja ete traitee");
        }
        return retraitsComptes.annulerRetrait(retraitId, motif, moi);
    }
}
