package tg.parcauto.api.pointdevente.financement;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.apport.ApportPdv;
import tg.parcauto.api.pointdevente.apport.ApportPdvRepository;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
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
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Calcul d'un compte de produits finances : son solde, sa situation et son releve,
 * a partir des apports, des ventes, des achats, des pertes et des retraits.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CalculCompteSpecialService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final PerimetreCompteRepository perimetres;
    private final EcritureCompteRepository ecritures;
    private final MouvementsFinancesRepository mouvements;
    private final ApportPdvRepository apports;
    private final ArticleRepository articles;
    private final UtilisateurRepository utilisateurs;
    private final RetraitCompteRepository retraits;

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

    /** Donnees communes a tous les comptes : perimetre complet, catalogue, noms des associes. */
    record Contexte(List<PerimetreCompte> lignes, Map<Long, Article> catalogue, Map<Long, String> noms) {

        String nom(Long associeId) {
            return noms.getOrDefault(associeId, "Associe #" + associeId);
        }
    }

    record Calcul(Situation situation, List<Mouvement> releve, Map<Long, BigDecimal> apportsParFinanceur) {
    }

    Contexte contexte() {
        Map<Long, String> noms = utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger())
                .stream().collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
        return new Contexte(perimetres.toutes(),
                articles.findAll().stream().collect(Collectors.toMap(Article::getId, Function.identity())), noms);
    }

    Calcul calculer(CompteSpecial c, Contexte ctx) {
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

    static Long compteDe(Contexte ctx, List<PerimetreCompte> lignes, Long articleId, Instant date) {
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

    static Set<Long> articlesCouverts(Long compteId, List<PerimetreCompte> lignes,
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
    static Map<Long, Long> affectation(List<PerimetreCompte> lignes, List<Article> catalogue, Instant instant) {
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
}
