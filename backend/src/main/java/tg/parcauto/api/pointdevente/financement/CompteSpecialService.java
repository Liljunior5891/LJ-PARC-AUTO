package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.apport.ApportPdv;
import tg.parcauto.api.pointdevente.apport.ApportPdvRepository;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Categorie;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Comptes speciaux des produits finances par des associes (option « associes »).
 * <p>
 * Le compte est virtuel : il suit l'argent affecte a un groupe de produits.
 * Credit : apports des financeurs, capital d'ouverture, affectations de
 * l'entreprise, cout d'achat des ventes encaissees, stock rendu a l'entreprise.
 * Debit : stock repris a l'entree d'un produit (et, a l'etape suivante, les
 * achats). La marge n'y passe pas : elle reste partagee selon les parts de marge.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteSpecialService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final CompteSpecialRepository comptes;
    private final PerimetreCompteRepository perimetres;
    private final FinanceurCompteRepository financeurs;
    private final EcritureCompteRepository ecritures;
    private final MouvementsFinancesRepository mouvements;
    private final ApportPdvRepository apports;
    private final ArticleRepository articles;
    private final CategorieRepository categories;
    private final UtilisateurRepository utilisateurs;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final RetraitCompteRepository retraits;
    private final tg.parcauto.api.pointdevente.tresorerie.TresorerieService tresorerie;
    private final tg.parcauto.api.pointdevente.associe.AssocieService associesService;

    // ------------------------------------------------------------------ dto

    public record CompteRequete(@NotBlank @Size(max = 120) String nom, @Size(max = 500) String note) {
    }

    /** Remplace les produits et categories du compte. */
    public record PerimetreRequete(@NotNull List<Long> articleIds, @NotNull List<Long> categorieIds) {
    }

    public record FinanceurRequete(@NotNull Long associeId,
                                   @NotNull @Positive @DecimalMax("100") BigDecimal tauxFinancement,
                                   @DecimalMin("0") @DecimalMax("100") BigDecimal tauxMarge) {
    }

    /** {@code tauxMarge} : sa part de marge sur ces produits ; nul = egale au taux de financement. */
    public record FinanceursRequete(@NotNull List<@Valid FinanceurRequete> financeurs, boolean marges) {
    }

    public record FinanceurAssistant(@NotNull Long associeId, @NotNull @Positive @DecimalMax("100") BigDecimal tauxFinancement,
                                     @DecimalMin("0") @DecimalMax("100") BigDecimal tauxMarge) {
    }

    /** Part du stock en magasin apportee par un financeur (nul = l'entreprise). */
    public record ApportStock(Long associeId, @NotNull @DecimalMin("0") BigDecimal montant) {
    }

    /**
     * Creation d'un compte en une fois : produits, financeurs (et leur part de marge),
     * stock en magasin reparti entre les financeurs.
     */
    public record Assistant(@Size(max = 120) String nom, @NotNull List<Long> articleIds, @NotNull List<Long> categorieIds,
                            @NotNull List<@Valid FinanceurAssistant> financeurs, boolean marges,
                            @NotNull List<@Valid ApportStock> apportsStock) {
    }

    /** Ce que l'assistant montre avant la creation : nom propose, produits et stock au cout. */
    public record Apercu(String nomPropose, int produits, BigDecimal valeurStock) {
    }

    /** Capital d'ouverture (d'un associe, ou de l'entreprise si associeId est nul) ou affectation de l'entreprise. */
    public record EcritureRequete(@NotNull EcritureCompte.Type type, Long associeId,
                                  @NotNull @Positive BigDecimal montant, @Size(max = 255) String libelle) {
    }

    public record Annulation(@NotBlank @Size(max = 500) String motif) {
    }

    public record Choix(Long id, String libelle) {
    }

    public record FinanceurDto(Long associeId, String nom, BigDecimal tauxFinancement) {
    }

    public record PerimetreDto(Long id, Long articleId, String articleNom, Long categorieId, String categorieNom,
                               Instant ajouteLe, Instant retireLe) {

        static PerimetreDto de(PerimetreCompte p) {
            return new PerimetreDto(p.getId(),
                    p.getArticle() == null ? null : p.getArticle().getId(),
                    p.getArticle() == null ? null : p.getArticle().getNom(),
                    p.getCategorie() == null ? null : p.getCategorie().getId(),
                    p.getCategorie() == null ? null : p.getCategorie().getNom(), p.getAjouteLe(), p.getRetireLe());
        }
    }

    /** Une ligne du releve : credit positif, debit negatif, solde apres l'operation. */
    public record Mouvement(Instant date, String type, String libelle, String reference, String financeur,
                            BigDecimal credit, BigDecimal debit, BigDecimal solde, Long ecritureId, boolean annule) {
    }

    /**
     * Ou en est le compte. {@code pertes} : pertes, casse et manques d'inventaire,
     * moins les surplus, que la marge rembourse au compte. {@code commandesEnCours} :
     * ce que les commandes fournisseurs passees et pas encore recues vont prendre.
     */
    public record Situation(BigDecimal apports, BigDecimal coutVentes, BigDecimal stockRepris, BigDecimal stockRendu,
                            BigDecimal achats, BigDecimal pertes, BigDecimal retraits, BigDecimal solde,
                            BigDecimal valeurStock,
                            BigDecimal capital, BigDecimal commandesEnCours, BigDecimal soldeApresCommandes) {
    }

    public record Resume(Long id, String nom, String note, Instant ouvertLe, boolean actif, List<FinanceurDto> financeurs,
                         int produits, int categories, Situation situation) {
    }

    public record Detail(Resume compte, List<PerimetreDto> perimetre, List<PerimetreDto> historique,
                         List<CalculCompte.Part> parts, List<Mouvement> releve, List<RetraitDto> retraits) {
    }

    /** Demande de retrait (montant voulu) ou de depart (tout l'avoir, calcule a la validation). */
    public record RetraitRequete(@NotNull Long associeId, @NotNull RetraitCompte.Type type, @Positive BigDecimal montant,
                                 @Size(max = 500) String motif) {
    }

    /** D'ou sort l'argent verse : compte de l'entreprise (banque) ou coffre d'un gerant. */
    public record Versement(@NotNull RetraitCompte.Source source, Long coffreId, @Size(max = 100) String banque,
                            @NotBlank @Size(max = 80) String reference, @NotNull LocalDate dateVersement) {
    }

    public record RetraitDto(Long id, String numero, Long compteId, String compteNom, RetraitCompte.Type type,
                             String typeLibelle, Long associeId, String associeNom, BigDecimal montantDemande,
                             BigDecimal montant, BigDecimal montantCompte, BigDecimal montantRachat, String motif,
                             RetraitCompte.Statut statut, String demandeParNom, Instant demandeLe,
                             RetraitCompte.Source source, String coffreNom, String banque, String reference,
                             LocalDate dateVersement, String traiteParNom, Instant traiteLe, String motifRefus,
                             Instant annuleLe, String annuleParNom, String motifAnnulation) {
    }

    // ------------------------------------------------------------ espace de l'associe

    /** Un compte vu par l'un de ses financeurs : sa part, ses produits, ses retraits. */
    public record MonCompte(Resume compte, List<PerimetreDto> perimetre, CalculCompte.Part maPart,
                            BigDecimal maximumRetrait, List<ProduitFinance> produits, List<CommandeEnCours> commandes,
                            List<Mouvement> releve, List<RetraitDto> mesRetraits, boolean demandeEnAttente) {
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

    /** Ce que le formulaire de validation propose : coffres des gerants (circuit des especes actif). */
    public record FormulaireVersement(boolean circuitActif, List<Choix> coffres) {
    }

    /** Ventes d'une session de caisse : total, part de chaque compte de produits finances, autres produits. */
    public record VentesSession(BigDecimal total, List<VentesCompte> comptes, BigDecimal autres) {
    }

    public record VentesCompte(Long compteId, String nom, List<FinanceurDto> financeurs, BigDecimal montant) {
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
        Contexte ctx = new Contexte(perimetres.toutes(),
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
            Long compte = compteDe(ctx, ctx.lignes(), (Long) l[0], (Instant) l[2]);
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
        Map<Long, List<FinanceurDto>> parCompteFinanceurs = !avecFinanceurs || parCompte.isEmpty() ? Map.of()
                : financeurs.findByCompteIdInOrderById(parCompte.keySet()).stream().collect(Collectors.groupingBy(
                        f -> f.getCompte().getId(), LinkedHashMap::new,
                        Collectors.mapping(f -> new FinanceurDto(f.getAssocieId(), ctx.nom(f.getAssocieId()), f.getTauxFinancement()),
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

    /** Ce que les formulaires proposent : associes, produits et categories libres ou deja dans ce compte. */
    public record Formulaire(List<Choix> associes, List<Choix> articles, List<Choix> categories) {
    }

    // ------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<Resume> lister() {
        reglages.exigerAssocies();
        Contexte ctx = contexte();
        return comptes.findAllByOrderByNomAsc().stream().map(c -> resume(c, ctx, calculer(c, ctx))).toList();
    }

    @Transactional(readOnly = true)
    public Detail detail(Long id) {
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        Contexte ctx = contexte();
        Calcul calcul = calculer(c, ctx);
        List<PerimetreCompte> lignes = ctx.lignes().stream().filter(p -> p.getCompte().getId().equals(id)).toList();
        Map<Long, BigDecimal> taux = new LinkedHashMap<>();
        Map<Long, String> noms = new HashMap<>();
        for (FinanceurCompte f : financeurs.findByCompteIdOrderById(id)) {
            taux.put(f.getAssocieId(), f.getTauxFinancement());
            noms.put(f.getAssocieId(), ctx.nom(f.getAssocieId()));
        }
        return new Detail(resume(c, ctx, calcul),
                lignes.stream().filter(p -> p.getRetireLe() == null).map(PerimetreDto::de).toList(),
                lignes.stream().filter(p -> p.getRetireLe() != null).map(PerimetreDto::de).toList(),
                CalculCompte.parts(taux, noms, calcul.apportsParFinanceur(), calcul.situation().capital()),
                calcul.releve(), retraits.findByCompteIdOrderByDemandeLeDescIdDesc(id).stream().map(this::dto).toList());
    }

    @Transactional(readOnly = true)
    public Formulaire formulaire(Long compteId) {
        reglages.exigerAssocies();
        List<PerimetreCompte> ouvertes = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null).toList();
        Set<Long> articlesPris = new HashSet<>();
        Set<Long> categoriesPrises = new HashSet<>();
        for (PerimetreCompte p : ouvertes) {
            if (p.getCompte().getId().equals(compteId)) {
                continue;
            }
            if (p.getArticle() != null) {
                articlesPris.add(p.getArticle().getId());
            } else {
                categoriesPrises.add(p.getCategorie().getId());
            }
        }
        return new Formulaire(
                comptesAssocies().stream().map(u -> new Choix(u.getId(), u.nomComplet())).toList(),
                articles.findAll().stream().filter(a -> !articlesPris.contains(a.getId()))
                        .sorted(Comparator.comparing(Article::getNom, String.CASE_INSENSITIVE_ORDER))
                        .map(a -> new Choix(a.getId(), a.getNom())).toList(),
                categories.findAll().stream().filter(c -> !categoriesPrises.contains(c.getId()))
                        .sorted(Comparator.comparing(Categorie::getNom, String.CASE_INSENSITIVE_ORDER))
                        .map(c -> new Choix(c.getId(), c.getNom())).toList());
    }

    /** Comptes dont l'associe est financeur, pour le formulaire des apports. */
    @Transactional(readOnly = true)
    public List<Choix> comptesFinancesPar(Long associeId) {
        return financeurs.findByAssocieId(associeId).stream()
                .map(FinanceurCompte::getCompte).filter(CompteSpecial::isActif)
                .map(c -> new Choix(c.getId(), c.getNom())).toList();
    }

    /** Les alertes de decouvert seront recalculees (apport enregistre ou annule). */
    public void oublierAlertes() {
        alertesEnCache.remove(ContexteEntreprise.exiger());
    }

    /**
     * Refuse d'annuler un apport deja depense ou retire : le solde du compte ou
     * l'avoir de l'apporteur passerait sous zero alors que l'argent est sorti.
     */
    @Transactional(readOnly = true)
    public void exigerAnnulationApport(Long compteId, Long associeId, BigDecimal montant) {
        Detail d = detail(compteId);
        BigDecimal solde = d.compte().situation().solde();
        if (solde.subtract(montant).signum() < 0) {
            throw new BusinessException("Annulation impossible : le compte " + d.compte().nom() + " n'a plus que "
                    + entier(solde.max(BigDecimal.ZERO)) + " F, le reste de l'apport a deja servi");
        }
        BigDecimal avoir = d.parts().stream().filter(p -> associeId != null && associeId.equals(p.associeId()))
                .findFirst().map(CalculCompte.Part::avoir).orElse(BigDecimal.ZERO);
        if (avoir.subtract(montant).signum() < 0) {
            throw new BusinessException("Annulation impossible : l'avoir de l'apporteur dans le compte " + d.compte().nom()
                    + " n'est plus que de " + entier(avoir.max(BigDecimal.ZERO)) + " F (retraits deja verses)");
        }
    }

    /** Refuse un apport vers un compte dont l'apporteur n'est pas financeur. */
    @Transactional(readOnly = true)
    public void exigerFinanceur(Long compteId, Long associeId) {
        CompteSpecial c = charger(compteId);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        if (associeId == null || financeurs.findByCompteIdOrderById(compteId).stream()
                .noneMatch(f -> f.getAssocieId().equals(associeId))) {
            throw new BusinessException("Seul un associe qui finance le compte " + c.getNom() + " peut y faire un apport");
        }
    }

    /** Compte dont le solde est negatif : l'entreprise lui avance de l'argent. */
    public record Alerte(Long compteId, String nom, BigDecimal solde, Instant depuis) {
    }

    private static final long ALERTES_VALIDITE_MS = 60 * 1000L;
    private final Map<Long, Map.Entry<Long, List<Alerte>>> alertesEnCache = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Comptes a decouvert, pour les notifications de l'administrateur et du gerant.
     * Le calcul relit ventes et stock : il est garde une minute par entreprise.
     */
    @Transactional(readOnly = true)
    public List<Alerte> alertes() {
        Long entreprise = ContexteEntreprise.exiger();
        long maintenant = System.currentTimeMillis();
        Map.Entry<Long, List<Alerte>> cache = alertesEnCache.get(entreprise);
        if (cache != null && maintenant - cache.getKey() < ALERTES_VALIDITE_MS) {
            return cache.getValue();
        }
        List<Alerte> resultat = new ArrayList<>();
        if (reglages.lire().associesActif()) {
            List<CompteSpecial> actifs = comptes.findAllByOrderByNomAsc().stream().filter(CompteSpecial::isActif).toList();
            if (!actifs.isEmpty()) {
                Contexte ctx = contexte();
                for (CompteSpecial c : actifs) {
                    Calcul calcul = calculer(c, ctx);
                    if (calcul.situation().solde().signum() < 0) {
                        // Depuis le dernier passage du solde sous zero (releve du plus recent au plus ancien).
                        Instant depuis = null;
                        for (Mouvement m : calcul.releve()) {
                            if (m.solde().signum() >= 0) {
                                break;
                            }
                            depuis = m.date();
                        }
                        resultat.add(new Alerte(c.getId(), c.getNom(), calcul.situation().solde(), depuis));
                    }
                }
            }
        }
        alertesEnCache.put(entreprise, Map.entry(maintenant, List.copyOf(resultat)));
        return resultat;
    }

    // ---------------------------------------------------------- ecriture

    @Transactional(readOnly = true)
    public Apercu apercu(PerimetreRequete r) {
        reglages.exigerAssocies();
        Set<Long> ids = produitsChoisis(r);
        BigDecimal valeur = BigDecimal.ZERO;
        if (!ids.isEmpty()) {
            for (Object[] v : mouvements.valeurStock(ids)) {
                valeur = valeur.add((BigDecimal) v[1]);
            }
        }
        return new Apercu(nomPropose(r), ids.size(), CalculCompte.arrondi(valeur));
    }

    /**
     * Cree le compte, ses produits, ses financeurs, leurs parts de marge et la
     * repartition du stock en magasin, le tout ou rien.
     */
    public Detail assistant(Assistant a, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        if (a.articleIds().isEmpty() && a.categorieIds().isEmpty()) {
            throw new BusinessException("Choisissez au moins une categorie ou un produit");
        }
        if (a.marges()) {
            BigDecimal totalMarge = a.financeurs().stream().map(f -> tauxMarge(f)).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (totalMarge.compareTo(CalculCompte.CENT) > 0) {
                throw new BusinessException("Les parts de marge depassent 100 %");
            }
        }
        String nom = a.nom() == null || a.nom().isBlank() ? nomPropose(new PerimetreRequete(a.articleIds(), a.categorieIds())) : a.nom();
        Long id = creer(new CompteRequete(nom, null)).id();
        remplacerPerimetre(id, new PerimetreRequete(a.articleIds(), a.categorieIds()), auteur);
        remplacerFinanceurs(id, new FinanceursRequete(a.financeurs().stream()
                .map(f -> new FinanceurRequete(f.associeId(), f.tauxFinancement(), f.tauxMarge())).toList(), false));
        for (ApportStock s : a.apportsStock()) {
            if (s.montant().signum() > 0) {
                ecrire(id, new EcritureRequete(s.associeId() == null ? EcritureCompte.Type.AFFECTATION : EcritureCompte.Type.OUVERTURE,
                        s.associeId(), s.montant(), "Part du stock en magasin - "
                        + (s.associeId() == null ? "Entreprise" : nomAssocie(s.associeId()))), auteur);
            }
        }
        if (a.marges()) {
            for (FinanceurAssistant f : a.financeurs()) {
                associesService.fixerParts(f.associeId(), a.articleIds(), a.categorieIds(), BigDecimal.ZERO);
            }
            for (FinanceurAssistant f : a.financeurs()) {
                associesService.fixerParts(f.associeId(), a.articleIds(), a.categorieIds(), tauxMarge(f));
            }
        }
        return detail(id);
    }

    private static BigDecimal tauxMarge(FinanceurAssistant f) {
        return f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge();
    }

    /** Produits que couvriraient ces lignes, sans ceux qu'un autre compte prend en direct. */
    private Set<Long> produitsChoisis(PerimetreRequete r) {
        Set<Long> pris = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null && p.getArticle() != null)
                .map(p -> p.getArticle().getId()).collect(Collectors.toSet());
        Set<Long> categoriesVoulues = new HashSet<>(r.categorieIds());
        Set<Long> ids = new HashSet<>(r.articleIds());
        for (Article a : articles.findAll()) {
            if (a.getCategorie() != null && categoriesVoulues.contains(a.getCategorie().getId()) && !pris.contains(a.getId())) {
                ids.add(a.getId());
            }
        }
        return ids;
    }

    /** Nom tire des categories et produits choisis, rendu unique. */
    private String nomPropose(PerimetreRequete r) {
        List<String> noms = new ArrayList<>();
        categories.findAllById(r.categorieIds()).forEach(c -> noms.add(capitale(c.getNom())));
        articles.findAllById(r.articleIds()).forEach(a -> noms.add(a.getNom()));
        String base = noms.isEmpty() ? "Produits finances" : String.join(", ", noms);
        base = tronquer(base, 110);
        String nom = base;
        for (int i = 2; comptes.existsByNomIgnoreCase(nom); i++) {
            nom = base + " " + i;
        }
        return nom;
    }

    private static String capitale(String texte) {
        String t = texte.trim().toLowerCase(java.util.Locale.FRENCH);
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    public Resume creer(CompteRequete r) {
        reglages.exigerAssocies();
        String nom = r.nom().trim();
        if (comptes.existsByNomIgnoreCase(nom)) {
            throw new BusinessException("Un compte special porte deja le nom " + nom);
        }
        CompteSpecial c = new CompteSpecial();
        c.setNom(nom);
        c.setNote(vide(r.note()));
        c.setOuvertLe(Instant.now());
        comptes.save(c);
        Contexte ctx = contexte();
        return resume(c, ctx, calculer(c, ctx));
    }

    public Resume modifier(Long id, CompteRequete r) {
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        String nom = r.nom().trim();
        if (comptes.existsByNomIgnoreCaseAndIdNot(nom, id)) {
            throw new BusinessException("Un compte special porte deja le nom " + nom);
        }
        c.setNom(nom);
        c.setNote(vide(r.note()));
        Contexte ctx = contexte();
        return resume(c, ctx, calculer(c, ctx));
    }

    /**
     * Remplace les produits et categories du compte. Un produit qui change de compte
     * y entre avec son stock, au cout d'achat (stock repris) ; celui qui en sort est
     * rachete au cout par l'entreprise (stock rendu), ou repris par le compte de sa
     * categorie. Les lignes retirees sont fermees, jamais effacees.
     */
    public Detail remplacerPerimetre(Long id, PerimetreRequete r, UtilisateurPrincipal auteur) {
        alertesEnCache.remove(ContexteEntreprise.exiger());
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        Set<Long> voulusArticles = new HashSet<>(r.articleIds().stream().filter(Objects::nonNull).toList());
        Set<Long> voulusCategories = new HashSet<>(r.categorieIds().stream().filter(Objects::nonNull).toList());
        List<PerimetreCompte> toutes = perimetres.toutes();
        List<PerimetreCompte> ouvertes = toutes.stream().filter(p -> p.getRetireLe() == null).toList();
        for (PerimetreCompte p : ouvertes) {
            if (p.getCompte().getId().equals(id)) {
                continue;
            }
            if (p.getArticle() != null && voulusArticles.contains(p.getArticle().getId())) {
                throw new BusinessException("Le produit " + p.getArticle().getNom() + " est deja finance par le compte "
                        + p.getCompte().getNom());
            }
            if (p.getCategorie() != null && voulusCategories.contains(p.getCategorie().getId())) {
                throw new BusinessException("La categorie " + p.getCategorie().getNom()
                        + " est deja financee par le compte " + p.getCompte().getNom());
            }
        }
        List<Article> catalogue = articles.findAll();
        Instant maintenant = Instant.now();
        Map<Long, Long> avant = affectation(ouvertes, catalogue, maintenant);

        List<PerimetreCompte> miennes = ouvertes.stream().filter(p -> p.getCompte().getId().equals(id)).toList();
        Set<Long> gardesArticles = new HashSet<>();
        Set<Long> gardesCategories = new HashSet<>();
        for (PerimetreCompte p : miennes) {
            boolean garde = p.getArticle() != null ? voulusArticles.contains(p.getArticle().getId())
                    : voulusCategories.contains(p.getCategorie().getId());
            if (garde) {
                (p.getArticle() != null ? gardesArticles : gardesCategories)
                        .add(p.getArticle() != null ? p.getArticle().getId() : p.getCategorie().getId());
            } else {
                p.setRetireLe(maintenant);
            }
        }
        perimetres.flush();
        List<PerimetreCompte> nouvelles = new ArrayList<>();
        for (Long articleId : voulusArticles) {
            if (!gardesArticles.contains(articleId)) {
                PerimetreCompte p = ligne(c, maintenant);
                p.setArticle(articles.findById(articleId).orElseThrow(() -> ResourceNotFoundException.of("Produit", articleId)));
                nouvelles.add(p);
            }
        }
        for (Long categorieId : voulusCategories) {
            if (!gardesCategories.contains(categorieId)) {
                PerimetreCompte p = ligne(c, maintenant);
                p.setCategorie(categories.findById(categorieId)
                        .orElseThrow(() -> ResourceNotFoundException.of("Categorie", categorieId)));
                nouvelles.add(p);
            }
        }
        perimetres.saveAll(nouvelles);
        perimetres.flush();

        List<PerimetreCompte> apres = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null).toList();
        Map<Long, Long> ensuite = affectation(apres, catalogue, maintenant);
        transfererStock(avant, ensuite, catalogue, maintenant, auteur);
        return detail(id);
    }

    /** Remplace les financeurs et leurs taux ; le total ne depasse pas 100 %, le reste revient a l'entreprise. */
    public Detail remplacerFinanceurs(Long id, FinanceursRequete r) {
        alertesEnCache.remove(ContexteEntreprise.exiger());
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        Set<Long> associes = comptesAssocies().stream().map(Utilisateur::getId).collect(Collectors.toSet());
        Set<Long> vus = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (FinanceurRequete f : r.financeurs()) {
            if (!associes.contains(f.associeId())) {
                throw ResourceNotFoundException.of("Associe", f.associeId());
            }
            if (!vus.add(f.associeId())) {
                throw new BusinessException("Un associe figure deux fois parmi les financeurs");
            }
            total = total.add(f.tauxFinancement());
        }
        if (total.compareTo(CalculCompte.CENT) > 0) {
            throw new BusinessException("Les taux de financement depassent 100 % (" + total.stripTrailingZeros().toPlainString() + " %)");
        }
        List<FinanceurCompte> actuels = financeurs.findByCompteIdOrderById(id);
        // Un financeur qui a encore de l'argent dans le compte ne sort que par un depart :
        // le retirer de la liste ferait passer son argent a l'entreprise sans le lui verser.
        if (actuels.stream().anyMatch(f -> !vus.contains(f.getAssocieId()))) {
            Map<Long, BigDecimal> nets = calculer(c, contexte()).apportsParFinanceur();
            for (FinanceurCompte f : actuels) {
                BigDecimal net = nets.getOrDefault(f.getAssocieId(), BigDecimal.ZERO);
                if (!vus.contains(f.getAssocieId()) && net.abs().compareTo(BigDecimal.ONE) >= 0) {
                    throw new BusinessException(nomAssocie(f.getAssocieId()) + " a encore " + entier(net)
                            + " F dans ce compte : enregistrez son depart pour lui verser son avoir");
                }
            }
        }
        Map<Long, FinanceurCompte> parAssocie = actuels.stream()
                .collect(Collectors.toMap(FinanceurCompte::getAssocieId, Function.identity()));
        for (FinanceurCompte f : actuels) {
            if (!vus.contains(f.getAssocieId())) {
                financeurs.delete(f);
            }
        }
        financeurs.flush();
        for (FinanceurRequete demande : r.financeurs()) {
            FinanceurCompte f = parAssocie.get(demande.associeId());
            if (f == null) {
                f = new FinanceurCompte();
                f.setCompte(c);
                f.setAssocieId(demande.associeId());
            }
            f.setTauxFinancement(demande.tauxFinancement().setScale(2, RoundingMode.HALF_UP));
            financeurs.save(f);
        }
        financeurs.flush();
        if (r.marges()) {
            BigDecimal totalMarge = r.financeurs().stream()
                    .map(f -> f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge()).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (totalMarge.compareTo(CalculCompte.CENT) > 0) {
                throw new BusinessException("Les parts de marge depassent 100 %");
            }
            List<PerimetreCompte> lignes = perimetres.toutes().stream()
                    .filter(p -> p.getCompte().getId().equals(id) && p.getRetireLe() == null).toList();
            List<Long> arts = lignes.stream().filter(p -> p.getArticle() != null).map(p -> p.getArticle().getId()).toList();
            List<Long> cats = lignes.stream().filter(p -> p.getCategorie() != null).map(p -> p.getCategorie().getId()).toList();
            // Les retires d'abord (leurs parts liberent la place), puis les financeurs gardes.
            for (FinanceurCompte f : actuels) {
                if (!vus.contains(f.getAssocieId())) {
                    associesService.fixerParts(f.getAssocieId(), arts, cats, BigDecimal.ZERO);
                }
            }
            for (FinanceurRequete f : r.financeurs()) {
                associesService.fixerParts(f.associeId(), arts, cats, BigDecimal.ZERO);
            }
            for (FinanceurRequete f : r.financeurs()) {
                associesService.fixerParts(f.associeId(), arts, cats, f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge());
            }
        }
        return detail(id);
    }

    /** Capital d'ouverture d'un financeur (ou de l'entreprise), ou affectation d'argent de l'entreprise. */
    public Detail ecrire(Long id, EcritureRequete r, UtilisateurPrincipal auteur) {
        alertesEnCache.remove(ContexteEntreprise.exiger());
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        if (r.type() != EcritureCompte.Type.OUVERTURE && r.type() != EcritureCompte.Type.AFFECTATION) {
            throw new BusinessException("Seuls le capital d'ouverture et l'affectation de l'entreprise se saisissent a la main");
        }
        if (r.type() == EcritureCompte.Type.AFFECTATION && r.associeId() != null) {
            throw new BusinessException("L'affectation vient de l'entreprise ; l'argent d'un associe entre par un apport de fonds");
        }
        String financeurNom = "Entreprise";
        if (r.associeId() != null) {
            if (financeurs.findByCompteIdOrderById(id).stream().noneMatch(f -> f.getAssocieId().equals(r.associeId()))) {
                throw new BusinessException("Cet associe ne finance pas le compte " + c.getNom());
            }
            financeurNom = utilisateurs.findById(r.associeId()).map(Utilisateur::nomComplet).orElse("Associe");
        }
        EcritureCompte e = nouvelle(c, r.type(), CalculCompte.arrondi(r.montant()), Instant.now(), auteur);
        e.setAssocieId(r.associeId());
        e.setFinanceurNom(financeurNom);
        e.setLibelle(r.libelle() == null || r.libelle().isBlank()
                ? r.type().getLibelle() + " - " + financeurNom : r.libelle().trim());
        ecritures.save(e);
        return detail(id);
    }

    /** Annule une ecriture saisie a la main ; le stock repris ou rendu suit le perimetre et ne s'annule pas. */
    public Detail annulerEcriture(Long id, Long ecritureId, String motif, UtilisateurPrincipal auteur) {
        alertesEnCache.remove(ContexteEntreprise.exiger());
        reglages.exigerAssocies();
        EcritureCompte e = ecritures.findById(ecritureId)
                .filter(x -> x.getCompte().getId().equals(id))
                .orElseThrow(() -> ResourceNotFoundException.of("Ecriture", ecritureId));
        if (e.getType() == EcritureCompte.Type.STOCK_REPRIS || e.getType() == EcritureCompte.Type.STOCK_RENDU) {
            throw new BusinessException("Le stock repris ou rendu suit les produits du compte : modifiez-les plutot");
        }
        if (e.getStatut() == EcritureCompte.Statut.ANNULE) {
            throw new BusinessException("L'ecriture " + e.getNumero() + " est deja annulee");
        }
        e.setStatut(EcritureCompte.Statut.ANNULE);
        e.setAnnuleLe(Instant.now());
        e.setAnnuleParNom(auteur.getNomComplet());
        e.setMotifAnnulation(motif.trim());
        return detail(id);
    }

    /** Ferme ou rouvre le compte ; ferme, il refuse les apports et les modifications de produits. */
    public Resume activer(Long id, boolean actif) {
        alertesEnCache.remove(ContexteEntreprise.exiger());
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        if (!actif && perimetres.toutes().stream()
                .anyMatch(p -> p.getCompte().getId().equals(id) && p.getRetireLe() == null)) {
            throw new BusinessException("Retirez d'abord les produits et categories du compte avant de le fermer");
        }
        c.setActif(actif);
        Contexte ctx = contexte();
        return resume(c, ctx, calculer(c, ctx));
    }

    // ------------------------------------------------------------ espace de l'associe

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
        Detail d = detail(id);
        CalculCompte.Part maPart = d.parts().stream().filter(p -> moi.getId().equals(p.associeId())).findFirst().orElseThrow();
        String monNom = maPart.nom();
        List<Mouvement> releve = d.releve().stream().map(m -> m.financeur() == null || m.financeur().equals(monNom)
                || m.financeur().equals("Entreprise") ? m
                : new Mouvement(m.date(), m.type(), m.libelle().replace(m.financeur(), "autre financeur"), m.reference(),
                "Autre financeur", m.credit(), m.debit(), m.solde(), null, m.annule())).toList();
        List<RetraitDto> mesRetraits = d.retraits().stream().filter(r -> r.associeId().equals(moi.getId())).toList();

        // Produits couverts aujourd'hui par le compte.
        Contexte ctx = contexte();
        Set<Long> ids = articlesCouverts(id, ctx.lignes(), ctx.catalogue().values(), Instant.now());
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
        Limite limite = limite(charger(id), moi.getId());
        Resume resume = d.compte();
        Resume moiSeul = new Resume(resume.id(), resume.nom(), resume.note(), resume.ouvertLe(), resume.actif(),
                resume.financeurs().stream().filter(f -> moi.getId().equals(f.associeId())).toList(),
                resume.produits(), resume.categories(), resume.situation());
        return new MonCompte(moiSeul, d.perimetre(), maPart, limite.maximum(), produits, commandes, releve,
                mesRetraits, mesRetraits.stream().anyMatch(r -> r.statut() == RetraitCompte.Statut.DEMANDE));
    }

    /** L'associe demande lui-meme un retrait ou son depart ; l'administrateur valide. */
    public RetraitDto demanderMonRetrait(Long id, MaDemande r, UtilisateurPrincipal moi) {
        return demanderRetrait(id, new RetraitRequete(moi.getId(), r.type(), r.montant(), r.motif()), moi);
    }

    /** L'associe annule sa propre demande, tant que l'administrateur ne l'a pas traitee. */
    public RetraitDto annulerMaDemande(Long retraitId, String motif, UtilisateurPrincipal moi) {
        RetraitCompte r = chargerRetrait(retraitId);
        if (!r.getAssocieId().equals(moi.getId())) {
            throw new BusinessException("Cette demande n'est pas la votre");
        }
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " a deja ete traitee");
        }
        return annulerRetrait(retraitId, motif, moi);
    }

    // ------------------------------------------------------------ retraits

    /**
     * Demande de retrait ou de depart d'un financeur, par l'administrateur ou le gerant.
     * Le montant est controle ici a titre indicatif, puis a nouveau a la validation.
     */
    public RetraitDto demanderRetrait(Long id, RetraitRequete r, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        alertesEnCache.remove(ContexteEntreprise.exiger());
        CompteSpecial c = charger(id);
        if (financeurs.findByCompteIdOrderById(id).stream().noneMatch(f -> f.getAssocieId().equals(r.associeId()))) {
            throw new BusinessException("Cet associe ne finance pas le compte " + c.getNom());
        }
        boolean enAttente = retraits.findByCompteIdOrderByDemandeLeDescIdDesc(id).stream()
                .anyMatch(x -> x.getAssocieId().equals(r.associeId()) && x.getStatut() == RetraitCompte.Statut.DEMANDE);
        if (enAttente) {
            throw new BusinessException("Une demande de cet associe attend deja la validation de l'administrateur");
        }
        RetraitCompte retrait = new RetraitCompte();
        retrait.setCompte(c);
        retrait.setNumero(numerotation.prochainNumero("CSR"));
        retrait.setType(r.type());
        retrait.setAssocieId(r.associeId());
        retrait.setAssocieNom(utilisateurs.findById(r.associeId()).map(Utilisateur::nomComplet).orElse("Associe"));
        if (r.type() == RetraitCompte.Type.RETRAIT) {
            if (r.montant() == null) {
                throw new BusinessException("Indiquez le montant du retrait");
            }
            BigDecimal montant = CalculCompte.arrondi(r.montant());
            Limite limite = limite(c, r.associeId());
            if (montant.compareTo(limite.maximum()) > 0) {
                throw new BusinessException("Retrait limite a " + entier(limite.maximum()) + " F : " + limite.raison());
            }
            retrait.setMontantDemande(montant);
        }
        retrait.setMotif(vide(r.motif()));
        retrait.setDemandeParNom(auteur.getNomComplet());
        retrait.setDemandeLe(Instant.now());
        retraits.save(retrait);
        return dto(retrait);
    }

    @Transactional(readOnly = true)
    public FormulaireVersement formulaireVersement() {
        boolean circuit = reglages.lire().circuitCaisseActif();
        return new FormulaireVersement(circuit, circuit
                ? tresorerie.coffres().stream().map(k -> new Choix(k.gerantId(), k.gerantNom() + " (" + entier(k.solde()) + " F)")).toList()
                : List.of());
    }

    /**
     * Validation par l'administrateur, avec le versement. Retrait : dans la limite du
     * solde du compte et de l'avoir du financeur. Depart : tout l'avoir ; la part que
     * le solde couvre sort du compte, le reste est rachete au cout par l'entreprise,
     * qui reprend aussi le taux de financement du partant.
     */
    public RetraitDto validerRetrait(Long retraitId, Versement v, UtilisateurPrincipal admin) {
        reglages.exigerAssocies();
        alertesEnCache.remove(ContexteEntreprise.exiger());
        RetraitCompte r = chargerRetrait(retraitId);
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " n'attend plus de validation");
        }
        if (v.dateVersement().isAfter(LocalDate.now(FUSEAU))) {
            throw new BusinessException("La date du versement ne peut pas etre dans le futur");
        }
        CompteSpecial c = r.getCompte();
        Limite limite = limite(c, r.getAssocieId());
        BigDecimal montantCompte;
        BigDecimal rachat;
        if (r.getType() == RetraitCompte.Type.RETRAIT) {
            if (r.getMontantDemande().compareTo(limite.maximum()) > 0) {
                throw new BusinessException("Retrait limite a " + entier(limite.maximum()) + " F : " + limite.raison());
            }
            montantCompte = r.getMontantDemande();
            rachat = BigDecimal.ZERO;
        } else {
            BigDecimal avoir = limite.avoir().max(BigDecimal.ZERO);
            montantCompte = avoir.min(limite.solde().max(BigDecimal.ZERO));
            rachat = avoir.subtract(montantCompte);
            FinanceurCompte f = financeurs.findByCompteIdOrderById(c.getId()).stream()
                    .filter(x -> x.getAssocieId().equals(r.getAssocieId())).findFirst()
                    .orElseThrow(() -> new BusinessException(r.getAssocieNom() + " ne finance plus ce compte"));
            r.setTauxFinancement(f.getTauxFinancement());
            financeurs.delete(f);
            // Il ne touche plus de marge sur les produits du compte.
            List<PerimetreCompte> lignes = perimetres.toutes().stream()
                    .filter(p -> p.getCompte().getId().equals(c.getId()) && p.getRetireLe() == null).toList();
            associesService.fixerParts(r.getAssocieId(),
                    lignes.stream().filter(p -> p.getArticle() != null).map(p -> p.getArticle().getId()).toList(),
                    lignes.stream().filter(p -> p.getCategorie() != null).map(p -> p.getCategorie().getId()).toList(),
                    BigDecimal.ZERO);
        }
        BigDecimal montant = montantCompte.add(rachat);
        r.setSource(v.source());
        if (v.source() == RetraitCompte.Source.COFFRE && montant.signum() > 0) {
            if (!reglages.lire().circuitCaisseActif()) {
                throw new BusinessException("Le coffre du gerant n'existe qu'avec le circuit des especes");
            }
            var coffre = tresorerie.coffres().stream().filter(k -> k.gerantId().equals(v.coffreId())).findFirst()
                    .orElseThrow(() -> new BusinessException("Choisissez le coffre d'ou sortent les especes"));
            if (coffre.solde().compareTo(montant) < 0) {
                throw new BusinessException("Le coffre de " + coffre.gerantNom() + " ne contient que " + entier(coffre.solde()) + " F");
            }
            r.setCoffreId(coffre.gerantId());
        } else if (v.source() == RetraitCompte.Source.COFFRE) {
            r.setSource(RetraitCompte.Source.BANQUE);
        }
        r.setMontantCompte(montantCompte);
        r.setMontantRachat(rachat);
        r.setMontant(montant);
        r.setBanque(vide(v.banque()));
        r.setReference(v.reference().trim());
        r.setDateVersement(v.dateVersement());
        r.setStatut(RetraitCompte.Statut.VALIDE);
        r.setTraiteParNom(admin.getNomComplet());
        r.setTraiteLe(Instant.now());
        return dto(r);
    }

    public RetraitDto refuserRetrait(Long retraitId, String motif, UtilisateurPrincipal admin) {
        reglages.exigerAssocies();
        RetraitCompte r = chargerRetrait(retraitId);
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " n'attend plus de validation");
        }
        r.setStatut(RetraitCompte.Statut.REFUSE);
        r.setMotifRefus(motif.trim());
        r.setTraiteParNom(admin.getNomComplet());
        r.setTraiteLe(Instant.now());
        return dto(r);
    }

    /**
     * Annulation : une demande par son auteur, le gerant ou l'administrateur ; un
     * versement valide par l'administrateur seul (l'argent est revenu). Un depart
     * annule rend au financeur son taux, si le total le permet encore.
     */
    public RetraitDto annulerRetrait(Long retraitId, String motif, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        alertesEnCache.remove(ContexteEntreprise.exiger());
        RetraitCompte r = chargerRetrait(retraitId);
        boolean admin = auteur.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
        if (r.getStatut() == RetraitCompte.Statut.VALIDE) {
            if (!admin) {
                throw new BusinessException("Seul l'administrateur annule un versement deja fait");
            }
            if (r.getType() == RetraitCompte.Type.DEPART && r.getTauxFinancement() != null) {
                List<FinanceurCompte> actuels = financeurs.findByCompteIdOrderById(r.getCompte().getId());
                BigDecimal total = actuels.stream().map(FinanceurCompte::getTauxFinancement).reduce(BigDecimal.ZERO, BigDecimal::add);
                if (actuels.stream().anyMatch(f -> f.getAssocieId().equals(r.getAssocieId()))) {
                    throw new BusinessException(r.getAssocieNom() + " finance de nouveau ce compte : retirez-le d'abord");
                }
                if (total.add(r.getTauxFinancement()).compareTo(CalculCompte.CENT) > 0) {
                    throw new BusinessException("Le taux de " + r.getAssocieNom() + " (" + r.getTauxFinancement().stripTrailingZeros().toPlainString()
                            + " %) ne tient plus dans les 100 % : ajustez d'abord les autres financeurs");
                }
                FinanceurCompte f = new FinanceurCompte();
                f.setCompte(r.getCompte());
                f.setAssocieId(r.getAssocieId());
                f.setTauxFinancement(r.getTauxFinancement());
                financeurs.save(f);
            }
        } else if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " est deja " + r.getStatut().name().toLowerCase());
        }
        r.setStatut(RetraitCompte.Statut.ANNULE);
        r.setAnnuleLe(Instant.now());
        r.setAnnuleParNom(auteur.getNomComplet());
        r.setMotifAnnulation(motif.trim());
        return dto(r);
    }

    /** Retraits et departs demandes dans la periode, tous comptes, les plus recents d'abord. */
    @Transactional(readOnly = true)
    public List<RetraitDto> retraitsDemandesEntre(Instant debut, Instant fin) {
        reglages.exigerAssocies();
        return retraits.findAll().stream()
                .filter(r -> !r.getDemandeLe().isBefore(debut) && r.getDemandeLe().isBefore(fin))
                .sorted(Comparator.comparing(RetraitCompte::getDemandeLe).reversed())
                .map(this::dto).toList();
    }

    /** Demandes de retrait en attente de l'administrateur, pour ses notifications. */
    @Transactional(readOnly = true)
    public List<RetraitDto> demandesEnAttente() {
        if (!reglages.lire().associesActif()) {
            return List.of();
        }
        return retraits.findByStatutOrderByDemandeLeAsc(RetraitCompte.Statut.DEMANDE).stream().map(this::dto).toList();
    }

    /** Ce qu'un financeur peut retirer : son avoir, dans la limite du solde du compte. */
    private record Limite(BigDecimal avoir, BigDecimal solde, BigDecimal maximum, String raison) {
    }

    private Limite limite(CompteSpecial c, Long associeId) {
        Detail d = detail(c.getId());
        BigDecimal avoir = d.parts().stream().filter(p -> associeId.equals(p.associeId())).findFirst()
                .map(CalculCompte.Part::avoir).orElse(BigDecimal.ZERO);
        BigDecimal solde = d.compte().situation().solde();
        BigDecimal maximum = avoir.min(solde).max(BigDecimal.ZERO);
        String raison = avoir.compareTo(solde) <= 0 ? "c'est l'avoir de ce financeur"
                : "c'est le solde du compte ; le reste de son avoir est dans le stock";
        return new Limite(avoir, solde, maximum, raison);
    }

    private RetraitDto dto(RetraitCompte r) {
        String coffreNom = r.getCoffreId() == null ? null
                : utilisateurs.findById(r.getCoffreId()).map(Utilisateur::nomComplet).orElse(null);
        return new RetraitDto(r.getId(), r.getNumero(), r.getCompte().getId(), r.getCompte().getNom(), r.getType(),
                r.getType().getLibelle(), r.getAssocieId(), r.getAssocieNom(), r.getMontantDemande(), r.getMontant(),
                r.getMontantCompte(), r.getMontantRachat(), r.getMotif(), r.getStatut(), r.getDemandeParNom(),
                r.getDemandeLe(), r.getSource(), coffreNom, r.getBanque(), r.getReference(), r.getDateVersement(),
                r.getTraiteParNom(), r.getTraiteLe(), r.getMotifRefus(), r.getAnnuleLe(), r.getAnnuleParNom(),
                r.getMotifAnnulation());
    }

    private RetraitCompte chargerRetrait(Long id) {
        return retraits.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Retrait", id));
    }

    private String nomAssocie(Long id) {
        return utilisateurs.findById(id).map(Utilisateur::nomComplet).orElse("Cet associe");
    }

    private static String entier(BigDecimal v) {
        return String.format(java.util.Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue())
                .replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    // ------------------------------------------------------------ calcul

    /** Donnees communes a tous les comptes : perimetre complet, catalogue, noms des associes. */
    private record Contexte(List<PerimetreCompte> lignes, Map<Long, Article> catalogue, Map<Long, String> noms) {

        String nom(Long associeId) {
            return noms.getOrDefault(associeId, "Associe #" + associeId);
        }
    }

    private record Calcul(Situation situation, List<Mouvement> releve, Map<Long, BigDecimal> apportsParFinanceur) {
    }

    private Contexte contexte() {
        Map<Long, String> noms = utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger())
                .stream().collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
        return new Contexte(perimetres.toutes(),
                articles.findAll().stream().collect(Collectors.toMap(Article::getId, Function.identity())), noms);
    }

    private Calcul calculer(CompteSpecial c, Contexte ctx) {
        List<PerimetreCompte> lignes = ctx.lignes();
        List<PerimetreCompte> miennes = lignes.stream().filter(p -> p.getCompte().getId().equals(c.getId())).toList();
        List<Brut> bruts = new ArrayList<>();
        Map<Long, BigDecimal> apportsParFinanceur = new LinkedHashMap<>();

        // Apports des associes destines au compte.
        BigDecimal totalApports = BigDecimal.ZERO;
        // Apports dates de chaque financeur : un depart ne solde que ce qui precede sa validation.
        List<ApportDate> datesApports = new ArrayList<>();
        for (ApportPdv a : apports.versCompteSpecial(c.getId())) {
            datesApports.add(new ApportDate(a.getAssocieId(), dateApport(a), a.getMontant()));
            totalApports = totalApports.add(a.getMontant());
            apportsParFinanceur.merge(a.getAssocieId(), a.getMontant(), BigDecimal::add);
            bruts.add(new Brut(dateApport(a), "APPORT",
                    "Apport de fonds", a.getNumero(), a.getApporteurNom(), a.getMontant(), null, false));
        }

        // Ecritures : ouverture, affectation, stock repris ou rendu.
        BigDecimal repris = BigDecimal.ZERO;
        BigDecimal rendu = BigDecimal.ZERO;
        for (EcritureCompte e : ecritures.findByCompteIdOrderByDateEcritureAscIdAsc(c.getId())) {
            boolean valide = e.getStatut() == EcritureCompte.Statut.VALIDE;
            if (valide) {
                switch (e.getType()) {
                    case OUVERTURE, AFFECTATION -> {
                        datesApports.add(new ApportDate(e.getAssocieId(), e.getDateEcriture(), e.getMontant()));
                        totalApports = totalApports.add(e.getMontant());
                        apportsParFinanceur.merge(e.getAssocieId(), e.getMontant(), BigDecimal::add);
                    }
                    case STOCK_REPRIS -> repris = repris.add(e.getMontant().negate());
                    case STOCK_RENDU -> rendu = rendu.add(e.getMontant());
                }
            }
            bruts.add(new Brut(e.getDateEcriture(), e.getType().name(), e.getLibelle(), e.getNumero(),
                    e.getFinanceurNom(), e.getMontant(), e.getId(), !valide));
        }

        // Retraits verses aux financeurs : ce qui sort du compte ; au depart, la part du stock
        // rachetee par l'entreprise passe du partant a l'entreprise sans toucher au solde.
        BigDecimal totalRetraits = BigDecimal.ZERO;
        List<RetraitCompte> verses = retraits.findByCompteIdOrderByDemandeLeDescIdDesc(c.getId()).stream()
                .filter(r -> r.getStatut() == RetraitCompte.Statut.VALIDE)
                .sorted(Comparator.comparing(RetraitCompte::getTraiteLe)).toList();
        for (RetraitCompte r : verses) {
            Instant date = r.getTraiteLe();
            if (r.getMontantCompte().signum() > 0) {
                totalRetraits = totalRetraits.add(r.getMontantCompte());
                apportsParFinanceur.merge(r.getAssocieId(), r.getMontantCompte().negate(), BigDecimal::add);
                bruts.add(new Brut(date, r.getType().name(), r.getType() == RetraitCompte.Type.DEPART
                        ? "Depart : part de l'avoir versee sur le solde" : "Retrait de capital", r.getNumero(),
                        r.getAssocieNom(), r.getMontantCompte().negate(), null, false));
            }
            if (r.getType() == RetraitCompte.Type.DEPART) {
                // Le partant sort a zero : ce qui reste a son nom (le stock rachete, et l'ecart
                // d'arrondi ou de perte entre son apport et son avoir) passe a l'entreprise.
                BigDecimal apresDepart = datesApports.stream()
                        .filter(x -> r.getAssocieId().equals(x.associeId()) && x.date().isAfter(date))
                        .map(ApportDate::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal reste = apportsParFinanceur.getOrDefault(r.getAssocieId(), BigDecimal.ZERO).subtract(apresDepart);
                apportsParFinanceur.merge(r.getAssocieId(), reste.negate(), BigDecimal::add);
                apportsParFinanceur.merge(null, reste, BigDecimal::add);
            }
            if (r.getMontantRachat().signum() > 0) {
                bruts.add(new Brut(date.plusMillis(1), "RACHAT", "Part du stock rachetee par l'entreprise : "
                        + CalculCompte.arrondi(r.getMontantRachat()).toPlainString() + " F (sans effet sur le solde)",
                        r.getNumero(), r.getAssocieNom(), BigDecimal.ZERO, null, false));
            }
        }

        // Cout d'achat des ventes encaissees des produits du compte, a la date de l'encaissement.
        BigDecimal coutVentes = BigDecimal.ZERO;
        Set<Long> produits = produitsDe(miennes, ctx.catalogue().values());
        if (!produits.isEmpty()) {
            Instant depuis = miennes.stream().map(PerimetreCompte::getAjouteLe).min(Comparator.naturalOrder()).orElseThrow();
            List<CalculCompte.LigneVendue> vendues = new ArrayList<>();
            for (Object[] l : mouvements.lignesVendues(produits, depuis)) {
                Long articleId = (Long) l[0];
                Instant date = (Instant) l[3];
                if (c.getId().equals(compteDe(ctx, lignes, articleId, date))) {
                    vendues.add(new CalculCompte.LigneVendue((Long) l[1], (String) l[2], date, (BigDecimal) l[4],
                            (BigDecimal) l[5], (BigDecimal) l[6]));
                }
            }
            List<CalculCompte.Reglement> reglements = new ArrayList<>();
            Set<Long> ventes = vendues.stream().map(CalculCompte.LigneVendue::venteId).collect(Collectors.toSet());
            if (!ventes.isEmpty()) {
                for (Object[] r : mouvements.reglements(ventes)) {
                    reglements.add(new CalculCompte.Reglement((Long) r[0], (Instant) r[1], (BigDecimal) r[2]));
                }
            }
            // Un releve lisible : le cout des ventes regroupe par jour, les reglements a part.
            Map<LocalDate, BigDecimal> parJour = new LinkedHashMap<>();
            Map<LocalDate, Integer> ticketsParJour = new HashMap<>();
            for (CalculCompte.CoutEncaisse e : CalculCompte.coutsEncaisses(vendues, reglements)) {
                coutVentes = coutVentes.add(e.montant());
                if (e.reglement()) {
                    bruts.add(new Brut(e.date(), "REGLEMENT", "Cout d'une vente a credit reglee", e.numero(), null,
                            e.montant(), null, false));
                } else {
                    LocalDate jour = e.date().atZone(FUSEAU).toLocalDate();
                    parJour.merge(jour, e.montant(), BigDecimal::add);
                    ticketsParJour.merge(jour, 1, Integer::sum);
                }
            }
            for (Map.Entry<LocalDate, BigDecimal> j : parJour.entrySet()) {
                int n = ticketsParJour.get(j.getKey());
                bruts.add(new Brut(j.getKey().plusDays(1).atStartOfDay(FUSEAU).toInstant().minusSeconds(1), "VENTES",
                        "Cout d'achat des ventes du jour (" + n + (n > 1 ? " tickets)" : " ticket)"), null, null,
                        j.getValue(), null, false));
            }
        }

        // Achats : lots ouverts par une reception ou une entree, au cout ; surplus d'inventaire a part.
        BigDecimal achats = BigDecimal.ZERO;
        BigDecimal pertes = BigDecimal.ZERO;
        BigDecimal commandesEnCours = BigDecimal.ZERO;
        if (!produits.isEmpty()) {
            Instant depuis = miennes.stream().map(PerimetreCompte::getAjouteLe).min(Comparator.naturalOrder()).orElseThrow();
            Map<String, Brut> parReference = new LinkedHashMap<>();
            for (Object[] l : mouvements.entrees(produits, depuis)) {
                Instant date = (Instant) l[1];
                if (!c.getId().equals(compteDe(ctx, lignes, (Long) l[0], date))) {
                    continue;
                }
                BigDecimal valeur = CalculCompte.arrondi((BigDecimal) l[4]);
                if (valeur.signum() == 0) {
                    continue;
                }
                boolean surplus = l[2] == tg.parcauto.api.pointdevente.stock.LotStock.Origine.INVENTAIRE;
                String reference = l[3] == null ? null : l[3].toString();
                if (surplus) {
                    pertes = pertes.subtract(valeur);
                } else {
                    achats = achats.add(valeur);
                }
                // Une reception de plusieurs produits fait une seule ligne du releve.
                String cle = (surplus ? "S|" : "A|") + date.atZone(FUSEAU).toLocalDate() + "|" + reference;
                Brut avant = parReference.get(cle);
                parReference.put(cle, new Brut(avant == null ? date : avant.date(), surplus ? "SURPLUS" : "ACHAT",
                        surplus ? "Surplus d'inventaire, pris sur la marge" : "Achat de marchandise (entree en stock)",
                        reference, null, (avant == null ? BigDecimal.ZERO : avant.montant()).subtract(valeur), null, false));
            }
            bruts.addAll(parReference.values());

            // Pertes, casse, sorties et manques d'inventaire : la marge les rembourse au compte.
            for (Object[] m : mouvements.sortiesHorsVente(produits, depuis)) {
                Instant date = (Instant) m[1];
                if (!c.getId().equals(compteDe(ctx, lignes, (Long) m[0], date))) {
                    continue;
                }
                BigDecimal cout = m[5] == null ? BigDecimal.ZERO : (BigDecimal) m[5];
                BigDecimal valeur = CalculCompte.arrondi(((BigDecimal) m[4]).negate().multiply(cout));
                if (valeur.signum() == 0) {
                    continue;
                }
                pertes = pertes.add(valeur);
                Article a = ctx.catalogue().get((Long) m[0]);
                String quoi = ((tg.parcauto.api.pointdevente.stock.TypeMouvementStock) m[2]).getLibelle();
                bruts.add(new Brut(date, "PERTE", quoi + " : " + (a == null ? "produit" : a.getNom())
                        + " — remboursee par la marge", m[3] == null ? null : m[3].toString(), null, valeur, null, false));
            }

            // Commandes passees, pas encore recues : elles prendront sur le solde a leur reception.
            Set<Long> actuelsCommandes = articlesCouverts(c.getId(), lignes, ctx.catalogue().values(), Instant.now());
            if (!actuelsCommandes.isEmpty()) {
                for (Object[] l : mouvements.commandesEnCours(actuelsCommandes)) {
                    commandesEnCours = commandesEnCours.add((BigDecimal) l[2]);
                }
            }
        }

        // Releve chronologique avec solde courant.
        bruts.sort(Comparator.comparing(Brut::date));
        List<Mouvement> releve = new ArrayList<>();
        BigDecimal solde = BigDecimal.ZERO;
        for (Brut b : bruts) {
            if (!b.annule()) {
                solde = solde.add(b.montant());
            }
            releve.add(new Mouvement(b.date(), b.type(), b.libelle(), b.reference(), b.financeur(),
                    b.montant().signum() >= 0 ? b.montant() : BigDecimal.ZERO,
                    b.montant().signum() < 0 ? b.montant().negate() : BigDecimal.ZERO,
                    solde, b.ecritureId(), b.annule()));
        }
        java.util.Collections.reverse(releve);

        // Stock actuel des produits du compte, au cout d'achat.
        Set<Long> actuels = articlesCouverts(c.getId(), lignes, ctx.catalogue().values(), Instant.now());
        BigDecimal valeurStock = BigDecimal.ZERO;
        if (!actuels.isEmpty()) {
            for (Object[] v : mouvements.valeurStock(actuels)) {
                valeurStock = valeurStock.add((BigDecimal) v[1]);
            }
        }
        valeurStock = CalculCompte.arrondi(valeurStock);
        solde = CalculCompte.arrondi(solde);
        commandesEnCours = CalculCompte.arrondi(commandesEnCours);
        return new Calcul(new Situation(CalculCompte.arrondi(totalApports), CalculCompte.arrondi(coutVentes),
                CalculCompte.arrondi(repris), CalculCompte.arrondi(rendu), CalculCompte.arrondi(achats),
                CalculCompte.arrondi(pertes), CalculCompte.arrondi(totalRetraits), solde, valeurStock,
                solde.add(valeurStock), commandesEnCours,
                solde.subtract(commandesEnCours)), releve, apportsParFinanceur);
    }

    private static Long compteDe(Contexte ctx, List<PerimetreCompte> lignes, Long articleId, Instant date) {
        Article a = ctx.catalogue().get(articleId);
        Long categorie = a == null || a.getCategorie() == null ? null : a.getCategorie().getId();
        return CalculCompte.compteDe(lignes, articleId, categorie, date);
    }

    /** Heure d'enregistrement pour un apport du jour meme ; debut de journee pour un apport antidate. */
    private static Instant dateApport(ApportPdv a) {
        Instant enregistre = a.getEnregistreLe();
        if (enregistre != null && enregistre.atZone(FUSEAU).toLocalDate().equals(a.getDateApport())) {
            return enregistre;
        }
        return a.getDateApport().atStartOfDay(FUSEAU).toInstant().plusSeconds(1);
    }

    private record ApportDate(Long associeId, Instant date, BigDecimal montant) {
    }

    private record Brut(Instant date, String type, String libelle, String reference, String financeur,
                        BigDecimal montant, Long ecritureId, boolean annule) {
    }

    private Resume resume(CompteSpecial c, Contexte ctx, Calcul calcul) {
        List<PerimetreCompte> ouvertes = ctx.lignes().stream()
                .filter(p -> p.getCompte().getId().equals(c.getId()) && p.getRetireLe() == null).toList();
        List<FinanceurDto> fins = financeurs.findByCompteIdOrderById(c.getId()).stream()
                .map(f -> new FinanceurDto(f.getAssocieId(), ctx.nom(f.getAssocieId()), f.getTauxFinancement())).toList();
        return new Resume(c.getId(), c.getNom(), c.getNote(), c.getOuvertLe(), c.isActif(), fins,
                (int) ouvertes.stream().filter(p -> p.getArticle() != null).count(),
                (int) ouvertes.stream().filter(p -> p.getCategorie() != null).count(), calcul.situation());
    }

    /** Produits qui ont pu, a un moment, etre finances par ce compte. */
    private static Set<Long> produitsDe(List<PerimetreCompte> miennes, java.util.Collection<Article> catalogue) {
        Set<Long> categoriesDuCompte = new HashSet<>();
        Set<Long> ids = new HashSet<>();
        for (PerimetreCompte p : miennes) {
            if (p.getArticle() != null) {
                ids.add(p.getArticle().getId());
            } else {
                categoriesDuCompte.add(p.getCategorie().getId());
            }
        }
        for (Article a : catalogue) {
            if (a.getCategorie() != null && categoriesDuCompte.contains(a.getCategorie().getId())) {
                ids.add(a.getId());
            }
        }
        return ids;
    }

    private static Set<Long> articlesCouverts(Long compteId, List<PerimetreCompte> lignes,
                                              java.util.Collection<Article> catalogue, Instant instant) {
        Set<Long> ids = new HashSet<>();
        for (Article a : catalogue) {
            Long cat = a.getCategorie() == null ? null : a.getCategorie().getId();
            if (compteId.equals(CalculCompte.compteDe(lignes, a.getId(), cat, instant))) {
                ids.add(a.getId());
            }
        }
        return ids;
    }

    /** Compte de chaque produit du catalogue a cet instant (absent : aucun compte). */
    private static Map<Long, Long> affectation(List<PerimetreCompte> lignes, List<Article> catalogue, Instant instant) {
        Map<Long, Long> resultat = new HashMap<>();
        for (Article a : catalogue) {
            Long cat = a.getCategorie() == null ? null : a.getCategorie().getId();
            Long compte = CalculCompte.compteDe(lignes, a.getId(), cat, instant);
            if (compte != null) {
                resultat.put(a.getId(), compte);
            }
        }
        return resultat;
    }

    /**
     * Le stock d'un produit qui change de compte suit au cout d'achat : rendu par
     * l'ancien compte (credit), repris par le nouveau (debit).
     */
    private void transfererStock(Map<Long, Long> avant, Map<Long, Long> apres, List<Article> catalogue,
                                 Instant maintenant, UtilisateurPrincipal auteur) {
        Set<Long> changes = new HashSet<>();
        for (Article a : catalogue) {
            if (!Objects.equals(avant.get(a.getId()), apres.get(a.getId()))) {
                changes.add(a.getId());
            }
        }
        if (changes.isEmpty()) {
            return;
        }
        Map<Long, BigDecimal> valeurs = new HashMap<>();
        for (Object[] v : mouvements.valeurStock(changes)) {
            valeurs.put((Long) v[0], CalculCompte.arrondi((BigDecimal) v[1]));
        }
        Map<Long, String> noms = catalogue.stream().collect(Collectors.toMap(Article::getId, Article::getNom));
        // Une ecriture par compte et par sens, avec le detail des produits dans le libelle.
        Map<Long, List<Long>> rendus = new LinkedHashMap<>();
        Map<Long, List<Long>> repris = new LinkedHashMap<>();
        for (Long articleId : changes) {
            if (valeurs.getOrDefault(articleId, BigDecimal.ZERO).signum() == 0) {
                continue;
            }
            if (avant.get(articleId) != null) {
                rendus.computeIfAbsent(avant.get(articleId), k -> new ArrayList<>()).add(articleId);
            }
            if (apres.get(articleId) != null) {
                repris.computeIfAbsent(apres.get(articleId), k -> new ArrayList<>()).add(articleId);
            }
        }
        rendus.forEach((compteId, ids) -> ecrireStock(compteId, EcritureCompte.Type.STOCK_RENDU, ids, valeurs, noms,
                maintenant, auteur));
        repris.forEach((compteId, ids) -> ecrireStock(compteId, EcritureCompte.Type.STOCK_REPRIS, ids, valeurs, noms,
                maintenant, auteur));
    }

    private void ecrireStock(Long compteId, EcritureCompte.Type type, List<Long> ids, Map<Long, BigDecimal> valeurs,
                             Map<Long, String> noms, Instant maintenant, UtilisateurPrincipal auteur) {
        BigDecimal total = ids.stream().map(valeurs::get).reduce(BigDecimal.ZERO, BigDecimal::add);
        EcritureCompte e = nouvelle(charger(compteId), type,
                type == EcritureCompte.Type.STOCK_REPRIS ? total.negate() : total, maintenant, auteur);
        String detail = ids.stream().map(noms::get).sorted().collect(Collectors.joining(", "));
        e.setLibelle(tronquer(type.getLibelle() + " au cout d'achat : " + detail, 255));
        ecritures.save(e);
    }

    // ------------------------------------------------------------ internes

    private EcritureCompte nouvelle(CompteSpecial c, EcritureCompte.Type type, BigDecimal montant, Instant date,
                                    UtilisateurPrincipal auteur) {
        EcritureCompte e = new EcritureCompte();
        e.setCompte(c);
        e.setNumero(numerotation.prochainNumero("CSE"));
        e.setType(type);
        e.setMontant(montant);
        e.setDateEcriture(date);
        e.setAuteurNom(auteur.getNomComplet());
        return e;
    }

    private static PerimetreCompte ligne(CompteSpecial c, Instant maintenant) {
        PerimetreCompte p = new PerimetreCompte();
        p.setCompte(c);
        p.setAjouteLe(maintenant);
        return p;
    }

    private CompteSpecial charger(Long id) {
        return comptes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Compte special", id));
    }

    private List<Utilisateur> comptesAssocies() {
        return utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.getRoles().contains(Role.ASSOCIE))
                .toList();
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }

    private static String tronquer(String texte, int max) {
        return texte.length() <= max ? texte : texte.substring(0, max - 1) + "…";
    }
}
