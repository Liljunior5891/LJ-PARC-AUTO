package tg.parcauto.api.pointdevente.stock;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.lieu.LieuStock;
import tg.parcauto.api.pointdevente.lieu.LieuStockService;
import tg.parcauto.api.pointdevente.lieu.StockLieu;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Seul point d'ecriture du stock : saisies manuelles, ventes et annulations
 * passent toutes par {@link #appliquer}, qui met a jour l'article et trace le
 * mouvement dans la meme transaction.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class StockService {

    private final ArticleRepository articleRepository;
    private final MouvementStockRepository repository;
    private final LieuStockService lieux;
    private final LotService lotsService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;

    /**
     * Verrouille les articles suivis en stock, dans l'ordre de leurs identifiants,
     * et relit leur stock en base. Deux caisses qui vendent le meme article au meme
     * instant passent l'une apres l'autre au lieu que la seconde soit refusee pour
     * conflit de version. Meme principe que RegistreService.verrouiller (agences).
     */
    public void verrouiller(java.util.Collection<Article> articles) {
        List<Article> suivis = articles.stream()
                .filter(a -> a.getId() != null && a.isSuiviStock())
                .collect(java.util.stream.Collectors.toMap(Article::getId, a -> a, (a, b) -> a, java.util.TreeMap::new))
                .values().stream().toList();
        if (suivis.isEmpty()) {
            return;
        }
        // Les changements en attente partent d'abord en base : le rafraichissement les effacerait sinon.
        em.flush();
        for (Article article : suivis) {
            em.refresh(article, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
    }

    public record Saisie(
            @NotNull Long articleId,
            @NotNull TypeMouvementStock type,
            /** Quantite deplacee, ou quantite comptee pour un inventaire. */
            @NotNull @PositiveOrZero BigDecimal quantite,
            @PositiveOrZero BigDecimal coutUnitaire,
            @Size(max = 255) String motif,
            /** Lieu concerne, quand l'entreprise a des entrepots ; le magasin principal sinon. */
            Long lieuId) {

        public Saisie(Long articleId, TypeMouvementStock type, BigDecimal quantite, BigDecimal coutUnitaire, String motif) {
            this(articleId, type, quantite, coutUnitaire, motif, null);
        }
    }

    /** Quantite comptee en rayon pour un article, lors d'un inventaire. */
    public record Comptage(@NotNull Long articleId, @NotNull @PositiveOrZero BigDecimal quantite) {
    }

    /** Feuille d'inventaire : tous les comptages valides ensemble. */
    public record Inventaire(
            @jakarta.validation.constraints.NotEmpty
            java.util.List<@jakarta.validation.Valid Comptage> comptages,
            @Size(max = 255) String motif,
            /** Lieu compte, quand l'entreprise a des entrepots ; le magasin principal sinon. */
            Long lieuId) {

        public Inventaire(java.util.List<Comptage> comptages, String motif) {
            this(comptages, motif, null);
        }
    }

    /** Bilan d'un inventaire : articles comptes, articles corriges et ecarts enregistres. */
    public record BilanInventaire(int comptes, int corriges, java.util.List<Reponse> ecarts) {
    }

    public record Reponse(
            Long id, Long articleId, String articleCode, String articleNom,
            TypeMouvementStock type, String typeLibelle, BigDecimal quantite, BigDecimal stockApres,
            BigDecimal coutUnitaire, Instant dateMouvement, String motif, Long venteId, String auteur,
            Long lieuId, String lieuNom, BigDecimal stockLieuApres) {

        public static Reponse de(MouvementStock m) {
            return new Reponse(
                    m.getId(), m.getArticle().getId(), m.getArticle().getCode(), m.getArticle().getNom(),
                    m.getType(), m.getType().getLibelle(), m.getQuantite(), m.getStockApres(),
                    m.getCoutUnitaire(), m.getDateMouvement(), m.getMotif(), m.getVenteId(), m.getCreePar(),
                    m.getLieu() == null ? null : m.getLieu().getId(), m.getLieu() == null ? null : m.getLieu().getNom(),
                    m.getStockLieuApres());
        }
    }

    @Transactional(readOnly = true)
    public Page<Reponse> historique(Long articleId, Pageable pageable) {
        Page<MouvementStock> page = articleId == null
                ? repository.findAllByOrderByDateMouvementDescIdDesc(pageable)
                : repository.findByArticleIdOrderByDateMouvementDescIdDesc(articleId, pageable);
        return page.map(Reponse::de);
    }

    /** Saisie manuelle : reception, sortie, perte ou inventaire. */
    public Reponse saisir(Saisie saisie) {
        if (!saisie.type().isManuel()) {
            throw new BusinessException("Les mouvements de vente sont generes par la caisse");
        }
        Article article = articleRepository.findById(saisie.articleId())
                .orElseThrow(() -> ResourceNotFoundException.of("Article", saisie.articleId()));
        if (!article.isSuiviStock()) {
            throw new BusinessException("Le stock de l'article " + article.getNom() + " n'est pas suivi");
        }
        if (saisie.type() != TypeMouvementStock.INVENTAIRE && saisie.quantite().signum() == 0) {
            throw new BusinessException("La quantite doit etre superieure a zero");
        }
        MouvementStock mouvement = appliquer(article, lieux.demande(saisie.lieuId()), saisie.type(),
                tg.parcauto.api.common.Arrondis.quantite(saisie.quantite(), article.getNom()),
                saisie.coutUnitaire(), saisie.motif(), null);
        if (saisie.type() == TypeMouvementStock.ENTREE && saisie.coutUnitaire() != null) {
            // Le dernier cout de reception devient le cout de reference pour la marge.
            article.setPrixAchat(saisie.coutUnitaire());
        }
        return Reponse.de(mouvement);
    }

    /**
     * Valide une feuille d'inventaire en une fois : chaque article dont la
     * quantite comptee differe du stock recoit un mouvement d'inventaire ; les
     * articles justes ne laissent pas de trace inutile.
     */
    public BilanInventaire inventaire(Inventaire inventaire) {
        String motif = inventaire.motif() == null || inventaire.motif().isBlank()
                ? "Inventaire" : inventaire.motif().trim();
        LieuStock lieu = lieux.cible(lieux.demande(inventaire.lieuId()));
        java.util.List<Reponse> ecarts = new java.util.ArrayList<>();
        java.util.Set<Long> vus = new java.util.HashSet<>();
        for (Comptage comptage : inventaire.comptages()) {
            if (!vus.add(comptage.articleId())) {
                throw new BusinessException("Un article figure deux fois sur la feuille d'inventaire");
            }
            Article article = articleRepository.findById(comptage.articleId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Article", comptage.articleId()));
            if (!article.isSuiviStock()) {
                throw new BusinessException("Le stock de l'article " + article.getNom() + " n'est pas suivi");
            }
            BigDecimal enStock = lieu == null ? article.getStockActuel() : lieux.ligne(lieu, article).getStock();
            BigDecimal comptee = tg.parcauto.api.common.Arrondis.quantite(comptage.quantite(), article.getNom());
            if (enStock.compareTo(comptee) != 0) {
                ecarts.add(Reponse.de(appliquer(article, lieu, TypeMouvementStock.INVENTAIRE, comptee,
                        null, motif, null)));
            }
        }
        return new BilanInventaire(inventaire.comptages().size(), ecarts.size(), ecarts);
    }

    /**
     * Applique un mouvement a un article. Une sortie ne peut pas rendre le stock
     * negatif : la caisse refuse de vendre ce qui n'existe pas en rayon. Une vente
     * ou une sortie ne peut pas non plus entamer ce qui est reserve pour un client ;
     * une perte ou un inventaire constatent une realite et restent possibles.
     */
    public MouvementStock appliquer(Article article, TypeMouvementStock type, BigDecimal quantite,
                                    BigDecimal coutUnitaire, String motif, Long venteId) {
        return appliquer(article, null, type, quantite, coutUnitaire, motif, venteId);
    }

    /** Meme chose dans un lieu ; sans lieu, le principal si le fonctionnement par lieu est actif. */
    public MouvementStock appliquer(Article article, LieuStock lieu, TypeMouvementStock type, BigDecimal quantite,
                                    BigDecimal coutUnitaire, String motif, Long venteId) {
        LieuStock cible = lieux.cible(lieu);
        if ((type == TypeMouvementStock.VENTE || type == TypeMouvementStock.SORTIE)) {
            boolean manque = cible == null
                    ? article.stockDisponible().compareTo(quantite) < 0 && article.getStockReserve().signum() > 0
                    : lieux.ligne(cible, article).disponible().compareTo(quantite) < 0;
            if (manque) {
                throw new BusinessException(insuffisant(article, cible));
            }
        }
        return ecrire(article, cible, type, quantite, coutUnitaire, motif, venteId);
    }

    /**
     * Marchandise rendue par un client (retour pour echange) : elle revient dans le
     * lieu, et dans les lots pris par la vente, a leur cout ({@code coutSiInconnu} sinon).
     */
    public MouvementStock retourClient(Article article, LieuStock lieu, BigDecimal quantite, BigDecimal coutSiInconnu,
                                       String motif, Long venteId) {
        MouvementStock m = ecrire(article, lieux.cible(lieu), TypeMouvementStock.RETOUR, quantite, null, motif, venteId);
        lotsService.restituer(article, quantite, SortieLot.Source.VENTE, venteId, coutSiInconnu);
        return m;
    }

    /**
     * Marchandise rendue abimee : elle revient puis sort aussitot en perte, au cout de
     * la vente. Elle ne repasse par aucun lot : les lots de la vente restent consommes
     * (la marchandise n'existe plus) et les plus anciens ne sont pas entames a tort.
     */
    public void retourClientAbime(Article article, LieuStock lieu, BigDecimal quantite, BigDecimal coutVente,
                                  String motifRetour, String motifPerte, Long venteId) {
        LieuStock cible = lieux.cible(lieu);
        ecrire(article, cible, TypeMouvementStock.RETOUR, quantite, null, motifRetour, venteId, true);
        ecrire(article, cible, TypeMouvementStock.PERTE, quantite, coutVente, motifPerte, venteId, false);
    }

    /** Ce qui n'est pas reserve pour un client, dans le lieu (ou pour l'article sans lieux). */
    public BigDecimal disponible(Article article, LieuStock lieu) {
        LieuStock cible = lieux.cible(lieu);
        return cible == null ? article.stockDisponible() : lieux.ligne(cible, article).disponible();
    }

    /** Stock physique (reserve compris) dans le lieu, ou de l'article sans lieux. */
    public BigDecimal physique(Article article, LieuStock lieu) {
        LieuStock cible = lieux.cible(lieu);
        return cible == null ? article.getStockActuel() : lieux.ligne(cible, article).getStock();
    }

    /**
     * Vente confirmee par le caissier alors qu'elle entame ce qui est reserve pour
     * d'autres clients : la marchandise sort quand meme (jamais au-dela du stock
     * physique) et ces clients seront servis au prochain arrivage.
     */
    public MouvementStock vendreSurReserve(Article article, LieuStock lieu, BigDecimal quantite, String motif, Long venteId) {
        return ecrire(article, lieux.cible(lieu), TypeMouvementStock.VENTE, quantite, null, motif, venteId);
    }

    /**
     * Vente deja faite (encaissee hors ligne) : elle sort ce qui est disponible,
     * sans jamais passer sous zero ni entamer les reservations, et renvoie la
     * quantite qui manquait, a regulariser par le gerant (reception oubliee, inventaire).
     */
    public BigDecimal sortieConstatee(Article article, LieuStock lieu, BigDecimal quantite, String motif, Long venteId) {
        LieuStock cible = lieux.cible(lieu);
        BigDecimal disponible = (cible == null ? article.stockDisponible() : lieux.ligne(cible, article).disponible())
                .max(BigDecimal.ZERO);
        BigDecimal sortie = quantite.min(disponible);
        if (sortie.signum() > 0) {
            ecrire(article, cible, TypeMouvementStock.VENTE, sortie, null, motif, venteId);
        }
        return quantite.subtract(sortie);
    }

    /** Vente non remise tout de suite : la marchandise reste en magasin, reservee au client. */
    public void reserver(Article article, BigDecimal quantite) {
        reserver(article, null, quantite);
    }

    public void reserver(Article article, LieuStock lieu, BigDecimal quantite) {
        LieuStock cible = lieux.cible(lieu);
        BigDecimal disponible = cible == null ? article.stockDisponible() : lieux.ligne(cible, article).disponible();
        if (disponible.compareTo(quantite) < 0) {
            throw new BusinessException(insuffisant(article, cible));
        }
        reserverSansLimite(article, cible, quantite);
    }

    /**
     * Vente sur arrivage (reglage de l'administrateur) ou solde annule : la reservation
     * peut depasser le stock. Le disponible devient negatif et la remise attendra la reception.
     */
    public void reserverSansLimite(Article article, BigDecimal quantite) {
        reserverSansLimite(article, null, quantite);
    }

    public void reserverSansLimite(Article article, LieuStock lieu, BigDecimal quantite) {
        LieuStock cible = lieux.cible(lieu);
        if (cible != null) {
            StockLieu s = lieux.ligne(cible, article);
            s.setReserve(s.getReserve().add(quantite));
        }
        article.setStockReserve(article.getStockReserve().add(quantite));
    }

    /** La vente est annulee : ce qui etait reserve redevient disponible. */
    public void liberer(Article article, BigDecimal quantite) {
        liberer(article, null, quantite);
    }

    public void liberer(Article article, LieuStock lieu, BigDecimal quantite) {
        LieuStock cible = lieux.cible(lieu);
        if (cible != null) {
            StockLieu s = lieux.ligne(cible, article);
            s.setReserve(s.getReserve().subtract(quantite).max(BigDecimal.ZERO));
        }
        article.setStockReserve(article.getStockReserve().subtract(quantite).max(BigDecimal.ZERO));
    }

    /** Remise au client de marchandise reservee : le stock sort, la reservation diminue d'autant. */
    public MouvementStock livrer(Article article, BigDecimal quantite, String motif, Long venteId) {
        return livrer(article, null, quantite, motif, venteId);
    }

    public MouvementStock livrer(Article article, LieuStock lieu, BigDecimal quantite, String motif, Long venteId) {
        LieuStock cible = lieux.cible(lieu);
        MouvementStock mouvement = ecrire(article, cible, TypeMouvementStock.VENTE, quantite, null, motif, venteId);
        liberer(article, cible, quantite);
        return mouvement;
    }

    /** Remise annulee : la marchandise revient en magasin et redevient reservee au client. */
    public MouvementStock annulerLivraison(Article article, BigDecimal quantite, String motif, Long venteId) {
        return annulerLivraison(article, null, null, quantite, motif, venteId);
    }

    /** La marchandise revient la d'ou elle est sortie ; la reservation suit le lieu de retrait actuel de la ligne. */
    public MouvementStock annulerLivraison(Article article, LieuStock source, LieuStock lieuRetrait, BigDecimal quantite,
                                           String motif, Long venteId) {
        MouvementStock mouvement = ecrire(article, lieux.cible(source), TypeMouvementStock.RETOUR, quantite, null, motif, venteId);
        reserverSansLimite(article, lieuRetrait, quantite);
        return mouvement;
    }

    /** Le gerant change le lieu de retrait : le nouveau lieu doit avoir la marchandise disponible. */
    public void deplacerReservation(Article article, LieuStock depuis, LieuStock vers, BigDecimal quantite) {
        reserver(article, vers, quantite);
        liberer(article, depuis, quantite);
    }

    /**
     * Annulation d'une vente : chaque quantite retourne dans le lieu d'ou elle est
     * reellement sortie, lu sur ses mouvements (une vente peut avoir ete servie a
     * plusieurs endroits si son lieu de retrait a change).
     */
    public void retournerVente(Long venteId, String motif) {
        Map<String, BigDecimal> nets = new LinkedHashMap<>();
        Map<String, MouvementStock> exemples = new HashMap<>();
        for (MouvementStock m : repository.findByVenteId(venteId)) {
            LieuStock lieu = lieux.cible(m.getLieu());
            String cle = m.getArticle().getId() + "/" + (lieu == null ? "" : lieu.getId());
            nets.merge(cle, m.getQuantite(), BigDecimal::add);
            exemples.putIfAbsent(cle, m);
        }
        nets.forEach((cle, net) -> {
            if (net.signum() < 0) {
                MouvementStock m = exemples.get(cle);
                ecrire(m.getArticle(), lieux.cible(m.getLieu()), TypeMouvementStock.RETOUR, net.negate(), null, motif, venteId);
            }
        });
    }

    /** Dernier mouvement d'un article portant ce motif ; nul s'il n'y en a pas. */
    @Transactional(readOnly = true)
    public MouvementStock mouvementDuMotif(Article article, String motif) {
        return repository.findFirstByArticleIdAndMotifOrderByIdDesc(article.getId(), motif).orElse(null);
    }

    /** Lieu du dernier mouvement portant ce motif : une annulation y remet ce qui en est sorti. */
    @Transactional(readOnly = true)
    public LieuStock lieuDuMouvement(Article article, String motif) {
        return repository.findFirstByArticleIdAndMotifOrderByIdDesc(article.getId(), motif)
                .map(MouvementStock::getLieu).orElse(null);
    }

    /** Depart d'un transfert : la marchandise quitte le lieu mais reste dans le total de l'entreprise. */
    public void sortirEnTransit(Article article, LieuStock source, BigDecimal quantite, String motif) {
        StockLieu s = lieux.ligne(source, article);
        if (s.disponible().compareTo(quantite) < 0) {
            throw new BusinessException("Stock insuffisant pour " + article.getNom() + " a " + source.getNom() + " : "
                    + s.disponible().max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " disponible(s)");
        }
        s.setStock(s.getStock().subtract(quantite));
        tracer(article, source, s, TypeMouvementStock.TRANSFERT_SORTIE, quantite.negate(), motif);
    }

    /** Arrivee d'un transfert, ou retour de la marchandise a son lieu de depart. */
    public void entrerDeTransit(Article article, LieuStock lieu, BigDecimal quantite, String motif) {
        StockLieu s = lieux.ligne(lieu, article);
        s.setStock(s.getStock().add(quantite));
        tracer(article, lieu, s, TypeMouvementStock.TRANSFERT_ENTREE, quantite, motif);
    }

    /** Marchandise perdue en route : elle n'etait plus dans aucun lieu, seul le total baisse. */
    public void perdreEnTransit(Article article, LieuStock lieu, BigDecimal quantite, String motif) {
        article.setStockActuel(article.getStockActuel().subtract(quantite).max(BigDecimal.ZERO));
        MouvementStock perte = tracer(article, lieu, lieux.ligne(lieu, article), TypeMouvementStock.PERTE,
                quantite.negate(), motif);
        coutDeSortie(perte, lotsService.consommer(article, quantite, SortieLot.Source.MOUVEMENT, perte.getId(), false));
    }

    private MouvementStock tracer(Article article, LieuStock lieu, StockLieu s, TypeMouvementStock type, BigDecimal quantite, String motif) {
        MouvementStock mouvement = new MouvementStock();
        mouvement.setArticle(article);
        mouvement.setLieu(lieu);
        mouvement.setType(type);
        mouvement.setQuantite(quantite);
        mouvement.setStockApres(article.getStockActuel());
        mouvement.setStockLieuApres(s.getStock());
        mouvement.setDateMouvement(Instant.now());
        mouvement.setMotif(motif);
        return repository.save(mouvement);
    }

    private String insuffisant(Article article, LieuStock lieu) {
        if (lieu != null) {
            StockLieu s = lieux.ligne(lieu, article);
            String autres = lieux.disponibilites(List.of(article.getId())).stream()
                    .filter(d -> !d.lieuId().equals(lieu.getId()) && d.disponible().signum() > 0)
                    .map(d -> d.lieuNom() + " : " + d.disponible().stripTrailingZeros().toPlainString())
                    .collect(Collectors.joining(", "));
            return "Stock insuffisant pour " + article.getNom() + " a " + lieu.getNom() + " : "
                    + s.disponible().max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " disponible(s)"
                    + (autres.isEmpty() ? "" : ". Autres lieux : " + autres);
        }
        return "Stock insuffisant pour " + article.getNom() + " : "
                + article.stockDisponible().max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " disponible(s)"
                + (article.getStockReserve().signum() > 0
                        ? ", " + article.getStockReserve().stripTrailingZeros().toPlainString() + " reserve(s) pour des clients"
                        : "");
    }

    private MouvementStock ecrire(Article article, LieuStock lieu, TypeMouvementStock type, BigDecimal quantite,
                                  BigDecimal coutUnitaire, String motif, Long venteId) {
        return ecrire(article, lieu, type, quantite, coutUnitaire, motif, venteId, true);
    }

    /** {@code lots} faux : le mouvement ne touche pas aux lots (perte d'un rendu abime). */
    private MouvementStock ecrire(Article article, LieuStock lieu, TypeMouvementStock type, BigDecimal quantite,
                                  BigDecimal coutUnitaire, String motif, Long venteId, boolean lots) {
        // Dans un lieu, c'est son stock qui ne peut pas passer sous zero ; le total de l'article suit de la meme variation.
        StockLieu ligne = lieu == null ? null : lieux.ligne(lieu, article);
        BigDecimal avant = ligne == null ? article.getStockActuel() : ligne.getStock();
        BigDecimal apres = type == TypeMouvementStock.INVENTAIRE
                ? quantite
                : avant.add(quantite.multiply(BigDecimal.valueOf(type.getSens())));
        if (apres.signum() < 0) {
            throw new BusinessException("Stock insuffisant pour " + article.getNom()
                    + (lieu == null ? "" : " a " + lieu.getNom())
                    + " : " + avant.stripTrailingZeros().toPlainString() + " disponible(s)");
        }
        BigDecimal variation = apres.subtract(avant);
        article.setStockActuel(article.getStockActuel().add(variation));
        if (ligne != null) {
            ligne.setStock(apres);
        }

        MouvementStock mouvement = new MouvementStock();
        mouvement.setArticle(article);
        mouvement.setLieu(lieu);
        mouvement.setType(type);
        mouvement.setQuantite(variation);
        mouvement.setStockApres(article.getStockActuel());
        mouvement.setStockLieuApres(ligne == null ? null : apres);
        mouvement.setCoutUnitaire(coutUnitaire);
        mouvement.setDateMouvement(Instant.now());
        mouvement.setMotif(motif == null || motif.isBlank() ? null : motif.trim());
        mouvement.setVenteId(venteId);
        repository.save(mouvement);
        if (lots) {
            suivreLots(mouvement, article, variation);
        }
        return mouvement;
    }

    /**
     * Les entrees ouvrent un lot, les sorties hors vente (sortie, perte, inventaire
     * en moins) prennent aux plus anciens. Ventes et retours de vente sont suivis
     * par la vente elle-meme, qui consomme ses lots des l'encaissement.
     */
    private void suivreLots(MouvementStock mouvement, Article article, BigDecimal variation) {
        if (variation.signum() == 0) {
            return;
        }
        switch (mouvement.getType()) {
            case ENTREE -> lotsService.entrer(article, variation, mouvement.getCoutUnitaire(),
                    LotStock.Origine.ENTREE, mouvement.getMotif());
            case INVENTAIRE -> {
                if (variation.signum() > 0) {
                    lotsService.entrer(article, variation, null, LotStock.Origine.INVENTAIRE, mouvement.getMotif());
                } else {
                    coutDeSortie(mouvement, lotsService.consommer(article, variation.negate(),
                            SortieLot.Source.MOUVEMENT, mouvement.getId(), false));
                }
            }
            case SORTIE, PERTE -> coutDeSortie(mouvement, lotsService.consommer(article, variation.negate(),
                    SortieLot.Source.MOUVEMENT, mouvement.getId(), false));
            default -> {
            }
        }
    }

    /** Une sortie hors vente garde le cout moyen des lots qu'elle a pris. */
    private static void coutDeSortie(MouvementStock mouvement, BigDecimal coutTotal) {
        if (coutTotal != null && mouvement.getCoutUnitaire() == null && mouvement.getQuantite().signum() != 0) {
            mouvement.setCoutUnitaire(coutTotal.divide(mouvement.getQuantite().abs(), 6, java.math.RoundingMode.HALF_UP));
        }
    }
}
