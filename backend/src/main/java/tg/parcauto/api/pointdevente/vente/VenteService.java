package tg.parcauto.api.pointdevente.vente;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.Arrondis;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Conditionnement;
import tg.parcauto.api.pointdevente.catalogue.ConditionnementRepository;
import tg.parcauto.api.pointdevente.materiaux.ClientPdv;
import tg.parcauto.api.pointdevente.materiaux.CompteClientService;
import tg.parcauto.api.pointdevente.materiaux.ReglageMateriauxService;
import tg.parcauto.api.pointdevente.materiaux.ReglementClientRepository;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.stock.TypeMouvementStock;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Encaissement et annulation des ventes.
 * <p>
 * Tout est recalcule ici a partir du catalogue : le poste de caisse transmet
 * articles, quantites et remises, jamais un prix ni un total. Ticket, lignes et
 * sorties de stock sont ecrits dans une seule transaction : une rupture de
 * stock decouverte en cours de route annule l'ensemble.
 * <p>
 * En quincaillerie, une vente peut aussi etre rattachee a un compte client,
 * faite a credit ou avec acompte, et porter sur un conditionnement (tonne,
 * botte, carton) qui sort plusieurs unites de base du stock.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class VenteService {

    private final VenteRepository repository;
    private final tg.parcauto.api.pointdevente.caisse.SessionTravailService sessionsTravail;
    private final ArticleRepository articleRepository;
    private final StockService stockService;
    private final tg.parcauto.api.pointdevente.stock.LotService lotsService;
    private final NumerotationService numerotation;
    private final ApplicationEventPublisher evenements;
    private final ConditionnementRepository conditionnementRepository;
    private final ReglageMateriauxService reglagesMateriaux;
    private final CompteClientService comptes;
    private final ReglementClientRepository reglementRepository;
    private final tg.parcauto.api.pointdevente.materiaux.SoldeResteRepository soldeRepository;
    private final tg.parcauto.api.pointdevente.materiaux.RetourClientRepository retoursClients;
    private final tg.parcauto.api.pointdevente.lieu.LieuStockService lieux;
    private final tg.parcauto.api.pointdevente.caisse.PerimetreCaisse perimetre;
    private final tg.parcauto.api.pointdevente.impression.ImpressionService impression;
    private final org.springframework.beans.factory.ObjectProvider<PrixCommandesEnLigne> prixCommandesEnLigne;
    private final tg.parcauto.api.pointdevente.reglage.ReglagePdvService reglagesPdv;
    private final tg.parcauto.api.pointdevente.materiaux.DepotClientService depotsClients;
    private final tg.parcauto.api.pointdevente.recette.RecettePlatService recettes;
    private final tg.parcauto.api.hotel.NoteDeChambre noteDeChambre;

    /** Ticket de la vente enregistree sous cette cle hors ligne, ou nul. */
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public VenteDto.Ticket ticketParCle(String cle) {
        return repository.findFirstByCleHorsLigne(cle).map(VenteDto.Ticket::de).orElse(null);
    }

    public VenteDto.Ticket encaisser(VenteDto.Encaissement demande, UtilisateurPrincipal caissier) {
        String cle = demande.cleHorsLigne() == null || demande.cleHorsLigne().isBlank() ? null : demande.cleHorsLigne().trim();
        if (cle != null) {
            // Renvoi d'une vente deja enregistree (reponse perdue) : le meme ticket, sans seconde vente.
            java.util.Optional<Vente> deja = repository.findFirstByCleHorsLigne(cle);
            if (deja.isPresent()) {
                return VenteDto.Ticket.de(deja.get());
            }
        }
        List<LigneVente> lignes = new ArrayList<>();
        // Commande en ligne : chaque article garde le prix paye par le client.
        java.util.Map<Long, BigDecimal> prixEnLigne = demande.commandeEnLigneId() == null ? java.util.Map.of()
                : prixCommandesEnLigne.getIfAvailable(() -> id -> java.util.Map.of()).prixParArticle(demande.commandeEnLigneId());
        for (VenteDto.LigneDemande demandeLigne : demande.lignes()) {
            Article article = articleRepository.findById(demandeLigne.articleId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Article", demandeLigne.articleId()));
            Conditionnement conditionnement = demandeLigne.conditionnementId() == null ? null
                    : conditionnement(article, demandeLigne.conditionnementId());
            LigneVente ligne = ligne(article, conditionnement, demandeLigne.quantite(), demandeLigne.remise(),
                    conditionnement == null ? prixEnLigne.get(article.getId()) : null);
            emporter(ligne, demandeLigne.quantiteLivree());
            if (demandeLigne.note() != null && !demandeLigne.note().isBlank()) {
                ligne.setNote(demandeLigne.note().trim());
            }
            tg.parcauto.api.pointdevente.lieu.LieuStock lieu = lieux.demande(demandeLigne.lieuId());
            if (lieu != null) {
                ligne.setLieu(lieu);
                // Lieu choisi sans quantite precise : tout se retirera avec le bon, sauf s'il s'agit du comptoir.
                if (demandeLigne.quantiteLivree() == null) {
                    emporter(ligne, BigDecimal.ZERO);
                }
            }
            if (demande.commandeEnLigneId() != null && ligne.resteALivrer().signum() > 0) {
                throw new BusinessException("Une commande en ligne se remet en une seule fois");
            }
            lignes.add(ligne);
        }
        accorderParts(lignes);
        Vente vente = encaisserLignes(lignes, demande.reglement(), demande.compte(), caissier, null);
        vente.setCleHorsLigne(cle);
        // Vente directe au comptoir : les articles des categories imprimees partent en cuisine.
        impression.bonsVente(vente);
        if (demande.commandeEnLigneId() != null) {
            // Commande en ligne remise et reglee : la boutique en ligne la clot (et peut refuser l'encaissement).
            vente.setEnLigne(true);
            evenements.publishEvent(new VenteEnLigneEncaissee(demande.commandeEnLigneId(), vente.getId(), vente.getTotalBrut()));
        }
        return VenteDto.Ticket.de(vente);
    }

    /** Resultat d'une vente faite hors ligne : la vente, et ce que le gerant doit regulariser. */
    public record VenteRejouee(Vente vente, List<String> manques, List<String> ecartsPrix) {
    }

    /**
     * Rejoue une vente encaissee sans connexion (especes seules) : au prix paye
     * par le client, sur la session de la caisse, a l'heure de l'appareil. Le stock
     * manquant ne la refuse pas : il est releve pour le gerant. Rien n'est
     * envoye en cuisine : l'appareil a deja imprime ses bons.
     */
    public VenteRejouee encaisserHorsLigne(VenteDto.VenteHorsLigne demande, UtilisateurPrincipal caissier, Long sessionId,
                                           boolean prixAccepte) {
        List<LigneVente> lignes = new ArrayList<>();
        List<String> ecarts = new ArrayList<>();
        // Tout ce que le gerant doit valider, liste en une fois : il voit l'ensemble avant de reprendre la vente.
        List<String> aValider = new ArrayList<>();
        for (VenteDto.LigneHorsLigne l : demande.lignes()) {
            Article article = articleRepository.findById(l.articleId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Article", l.articleId()));
            Conditionnement conditionnement = l.conditionnementId() == null ? null
                    : conditionnementRepository.findById(l.conditionnementId())
                    .filter(c -> c.getArticle().getId().equals(article.getId()))
                    .orElseThrow(() -> ResourceNotFoundException.of("Conditionnement", l.conditionnementId()));
            BigDecimal catalogue = conditionnement == null ? article.getPrixVente() : conditionnement.getPrixVente();
            BigDecimal prix = montant(l.prixUnitaire());
            if (!prixAccepte && catalogue != null && prix.compareTo(montant(catalogue)) < 0) {
                // Un prix plus bas que le catalogue ne passe qu'avec l'accord du gerant (reprise du conflit).
                aValider.add("prix de " + libelle(article, conditionnement) + " plus bas que le catalogue ("
                        + prix.stripTrailingZeros().toPlainString() + " F au lieu de "
                        + montant(catalogue).stripTrailingZeros().toPlainString() + " F)");
            }
            if (!prixAccepte && (!article.isActif() || article.isIngredient())) {
                // Article retire de la vente depuis : la vente ne passe qu'avec l'accord du gerant.
                aValider.add(libelle(article, conditionnement) + " n'est plus en vente");
            }
            if (catalogue != null && montant(catalogue).compareTo(prix) != 0) {
                ecarts.add(libelle(article, conditionnement) + " : " + prix.stripTrailingZeros().toPlainString() + " F au lieu de "
                        + montant(catalogue).stripTrailingZeros().toPlainString() + " F");
            }
            LigneVente ligne = ligne(article, conditionnement, l.quantite(), l.remise(), prix, false);
            if (l.note() != null && !l.note().isBlank()) {
                ligne.setNote(l.note().trim());
            }
            lignes.add(ligne);
        }
        if (!aValider.isEmpty()) {
            String detail = String.join(" ; ", aValider);
            if (detail.length() > 900) {
                detail = detail.substring(0, 900) + "...";
            }
            throw new BusinessException("A valider par le gerant : " + detail);
        }
        VenteDto.Reglement reglement = new VenteDto.Reglement(demande.remise(), ModePaiementPdv.ESPECES,
                demande.montantRecu(), null, demande.clientNom(), sessionId);
        verrouiller(lignes);
        Vente vente = enregistrer(lignes, reglement, caissier, null, null, null, demande.saisieLe(), false);
        vente.setHorsLigne(true);
        vente.setNumeroProvisoire(demande.numeroProvisoire());
        vente.setCleHorsLigne(demande.cle());
        tg.parcauto.api.pointdevente.lieu.LieuStock magasin = lieux.actif() ? lieux.lieuDeCaisse(vente.getSession().getCaisse()) : null;
        List<String> manques = new ArrayList<>();
        for (LigneVente ligne : vente.getLignes()) {
            if (ligne.stockSuivi()) {
                ligne.setLieu(magasin);
                // Le manque ne sera couvert par aucune reception : il est compte au dernier cout connu.
                coutParLots(ligne, vente, false);
                BigDecimal manque = stockService.sortieConstatee(ligne.getArticle(), magasin, ligne.getQuantiteBase(),
                        "Commande " + vente.getNumero() + " (hors ligne)", vente.getId());
                if (manque.signum() > 0) {
                    manques.add(ligne.getArticle().getNom() + " : " + manque.stripTrailingZeros().toPlainString()
                            + " " + (ligne.getArticle().getUnite() == null ? "unite(s)" : ligne.getArticle().getUnite()));
                }
            } else {
                manques.addAll(sortirRecette(ligne, vente, magasin));
            }
        }
        return new VenteRejouee(vente, manques, ecarts);
    }

    /**
     * Ligne de ticket au prix du catalogue, ou au prix garanti d'un devis
     * ({@code prixImpose} non nul). Un conditionnement (tonne, botte, carton)
     * a son propre prix et sort {@code coefficient} unites de base du stock.
     */
    public LigneVente ligne(Article article, Conditionnement conditionnement, BigDecimal quantite,
                            BigDecimal remise, BigDecimal prixImpose) {
        return ligne(article, conditionnement, quantite, remise, prixImpose, true);
    }

    /** {@code exigerEnVente} faux : vente deja faite hors ligne, l'article a pu etre retire depuis. */
    private LigneVente ligne(Article article, Conditionnement conditionnement, BigDecimal quantite,
                             BigDecimal remise, BigDecimal prixImpose, boolean exigerEnVente) {
        // Vente deja faite hors ligne : elle ne peut plus etre refusee, sa quantite est seulement arrondie.
        quantite = exigerEnVente ? Arrondis.quantite(quantite, article.getNom()) : quantite.setScale(3, RoundingMode.HALF_UP);
        if (exigerEnVente && (!article.isActif() || article.isIngredient())) {
            throw new BusinessException("L'article " + article.getNom() + " n'est plus en vente");
        }
        BigDecimal coefficient = conditionnement == null ? BigDecimal.ONE : conditionnement.getCoefficient();
        BigDecimal prix = prixImpose != null ? prixImpose
                : conditionnement == null ? article.getPrixVente() : conditionnement.getPrixVente();
        BigDecimal montant = Arrondis.francs(prix.multiply(quantite));
        BigDecimal remiseLigne = Arrondis.francs(remise);
        if (remiseLigne.compareTo(montant) > 0) {
            throw new BusinessException("La remise sur " + article.getNom() + " depasse le montant de la ligne");
        }
        LigneVente ligne = new LigneVente();
        ligne.setArticle(article);
        ligne.setSuiviStock(article.isSuiviStock());
        ligne.setConditionnement(conditionnement);
        ligne.setLibelle(libelle(article, conditionnement));
        ligne.setPrixUnitaire(prix);
        ligne.setPrixAchat(article.getPrixAchat() == null ? null
                : article.getPrixAchat().multiply(coefficient).setScale(6, RoundingMode.HALF_UP));
        ligne.setQuantite(quantite);
        ligne.setQuantiteBase(quantite.multiply(coefficient));
        ligne.setQuantiteLivree(quantite);
        ligne.setQuantiteBaseLivree(ligne.getQuantiteBase());
        ligne.setRemise(remiseLigne);
        ligne.setTotal(montant.subtract(remiseLigne));
        return ligne;
    }

    /**
     * Un produit retire dans plusieurs lieux fait plusieurs lignes : arrondies chacune de leur
     * cote, elles pourraient depasser d'un franc le prix du tout. Chaque part prend donc la
     * difference entre deux cumuls arrondis, et leur somme redonne exactement ce prix.
     */
    public static void accorderParts(List<LigneVente> lignes) {
        java.util.Map<List<Object>, BigDecimal> quantites = new java.util.HashMap<>();
        for (LigneVente l : lignes) {
            List<Object> cle = java.util.Arrays.asList(l.getArticle().getId(),
                    l.getConditionnement() == null ? null : l.getConditionnement().getId(),
                    l.getPrixUnitaire().stripTrailingZeros());
            BigDecimal avant = quantites.getOrDefault(cle, BigDecimal.ZERO);
            BigDecimal apres = avant.add(l.getQuantite());
            quantites.put(cle, apres);
            BigDecimal montant = Arrondis.francs(l.getPrixUnitaire().multiply(apres))
                    .subtract(Arrondis.francs(l.getPrixUnitaire().multiply(avant)));
            if (l.getRemise().compareTo(montant) > 0) {
                throw new BusinessException("La remise sur " + l.getLibelle() + " depasse le montant de la ligne");
            }
            l.setTotal(montant.subtract(l.getRemise()));
        }
    }

    /**
     * Ce que le client emporte de cette ligne ; le reste sera remis plus tard.
     * Un service, sans stock, n'a rien a remettre : il compte comme livre.
     */
    public void emporter(LigneVente ligne, BigDecimal emporte) {
        if (emporte == null || !ligne.stockSuivi()) {
            return;
        }
        if (emporte.signum() < 0 || emporte.compareTo(ligne.getQuantite()) > 0) {
            throw new BusinessException("La quantite emportee de " + ligne.getLibelle() + " depasse la quantite vendue");
        }
        ligne.fixerEmporte(emporte);
    }

    /**
     * Cout d'achat de la ligne pris aux lots les plus anciens (premier entre,
     * premier sorti), ramene a l'unite de vente de la ligne.
     */
    private void coutParLots(LigneVente ligne, Vente vente, boolean aCouvrir) {
        BigDecimal cout = lotsService.consommer(ligne.getArticle(), ligne.getQuantiteBase(),
                tg.parcauto.api.pointdevente.stock.SortieLot.Source.VENTE, vente.getId(), aCouvrir);
        ligne.setPrixAchat(tg.parcauto.api.pointdevente.stock.LotService.unitaire(cout, ligne.getQuantite()));
    }

    /** Libelle imprime : le produit, et son conditionnement s'il n'est pas vendu a l'unite de base. */
    public static String libelle(Article article, Conditionnement conditionnement) {
        String libelle = conditionnement == null ? article.getNom()
                : article.getNom() + " (" + conditionnement.getNom() + ")";
        return libelle.length() > 150 ? libelle.substring(0, 150) : libelle;
    }

    /** Conditionnement actif du produit, si les reglages autorisent la vente par conditionnement. */
    public Conditionnement conditionnement(Article article, Long conditionnementId) {
        if (!reglagesMateriaux.exiger().isConditionnementsActifs()) {
            throw new BusinessException("La vente par conditionnement est desactivee dans les reglages");
        }
        Conditionnement c = conditionnementRepository.findById(conditionnementId)
                .orElseThrow(() -> ResourceNotFoundException.of("Conditionnement", conditionnementId));
        if (!c.getArticle().getId().equals(article.getId())) {
            throw new BusinessException("Ce conditionnement n'est pas celui de " + article.getNom());
        }
        if (!c.isActif()) {
            throw new BusinessException("Le conditionnement " + c.getNom() + " de " + article.getNom()
                    + " n'est plus vendu");
        }
        return c;
    }

    /**
     * Enregistre un ticket et sort du stock, en unite de base, ce que le client
     * emporte ; le reste lui est reserve jusqu'a sa remise. {@code compte} porte le client et la vente a credit (quincaillerie) ;
     * {@code devisId} le devis accepte dont la vente est issue.
     */
    public Vente encaisserLignes(List<LigneVente> lignes, VenteDto.Reglement reglement, VenteDto.Compte compte,
                                 UtilisateurPrincipal caissier, Long devisId) {
        return encaisserLignes(lignes, reglement, compte, caissier, devisId, false);
    }

    /** {@code remiseApprouvee} : remises deja accordees par un gerant (son devis), sans plafond pour le caissier. */
    public Vente encaisserLignes(List<LigneVente> lignes, VenteDto.Reglement reglement, VenteDto.Compte compte,
                                 UtilisateurPrincipal caissier, Long devisId, boolean remiseApprouvee) {
        // Une autre caisse qui vend les memes articles attend la fin de cette vente.
        verrouiller(lignes);
        Vente vente = enregistrer(lignes, reglement, caissier, null, null, compte, null, remiseApprouvee);
        vente.setDevisId(devisId);
        vente.setRemisesMasquees(compte != null && compte.remisesMasquees());
        // Le caissier a confirme : la vente peut entamer le reserve d'autres clients, ou depasser le stock
        // (le surplus est alors livre a l'arrivage). Le gerant en est averti.
        boolean force = compte != null && compte.stockConfirme() && reglagesMateriaux.estMateriaux();
        List<String> forces = new ArrayList<>();
        boolean resteALivrer = vente.getLignes().stream().anyMatch(l -> l.resteALivrer().signum() > 0);
        boolean surArrivage = false;
        boolean multiLieux = lieux.actif();
        tg.parcauto.api.pointdevente.lieu.LieuStock magasin = multiLieux ? lieux.lieuDeCaisse(vente.getSession().getCaisse()) : null;
        if (resteALivrer) {
            surArrivage = reglagesMateriaux.exiger().isVenteSurArrivage();
            // Avec des entrepots, le bon de retrait fait foi : son porteur est servi, avec ou sans fiche client.
            if (!multiLieux) {
                if (!reglagesMateriaux.exiger().isLivraisonDifferee()) {
                    throw new BusinessException("La livraison en plusieurs fois est desactivee dans les reglages");
                }
                if (vente.getClient() == null) {
                    throw new BusinessException("Choisissez la fiche du client a qui le reste sera livre");
                }
            }
        }
        for (LigneVente ligne : vente.getLignes()) {
            if (ligne.stockSuivi()) {
                // Toute la ligne, part a remettre plus tard comprise : la marge est figee a la vente.
                coutParLots(ligne, vente, surArrivage || force);
                if (multiLieux) {
                    if (ligne.getLieu() == null) {
                        ligne.setLieu(magasin);
                    }
                    if (!ligne.getLieu().getId().equals(magasin.getId()) && ligne.baseDejaLivree().signum() > 0) {
                        throw new BusinessException(ligne.getLibelle() + " se retire a " + ligne.getLieu().getNom()
                                + " : le client ne peut pas l'emporter depuis cette caisse");
                    }
                }
                BigDecimal disponible = force ? stockService.disponible(ligne.getArticle(), ligne.getLieu()) : null;
                if (ligne.baseDejaLivree().signum() > 0) {
                    if (force && disponible.compareTo(ligne.baseDejaLivree()) < 0) {
                        // La confirmation couvre le reserve d'autres clients et ce qui reste a livrer,
                        // jamais ce que le client emporte au-dela du stock present dans le lieu.
                        BigDecimal present = stockService.physique(ligne.getArticle(), ligne.getLieu()).max(BigDecimal.ZERO);
                        if (present.compareTo(ligne.baseDejaLivree()) < 0) {
                            throw new BusinessException(ligne.getArticle().getNom() + " : seulement " + quantiteTexte(present)
                                    + " en stock" + (ligne.getLieu() == null ? "" : " a " + ligne.getLieu().getNom())
                                    + " pour ce que le client emporte maintenant. Mettez le reste en « reste a livrer » :"
                                    + " il sera remis a l'arrivage.");
                        }
                        stockService.vendreSurReserve(ligne.getArticle(), ligne.getLieu(), ligne.baseDejaLivree(),
                                "Commande " + vente.getNumero() + " (stock reserve entame, confirme par le caissier)", vente.getId());
                        forces.add(ligne.getArticle().getNom() + " : "
                                + quantiteTexte(ligne.baseDejaLivree().subtract(disponible.max(BigDecimal.ZERO)))
                                + " pris sur le stock reserve");
                    } else {
                        stockService.appliquer(ligne.getArticle(), ligne.getLieu(), TypeMouvementStock.VENTE, ligne.baseDejaLivree(),
                                null, "Commande " + vente.getNumero(), vente.getId());
                    }
                    if (disponible != null) {
                        disponible = disponible.subtract(ligne.baseDejaLivree());
                    }
                }
                if (ligne.resteBaseALivrer().signum() > 0) {
                    if (force && disponible.compareTo(ligne.resteBaseALivrer()) < 0) {
                        // Ce qui depasse le disponible : d'abord le reserve d'autres clients (la marchandise
                        // est la), puis, au-dela du stock physique, ce qui attendra l'arrivage.
                        BigDecimal reste = ligne.resteBaseALivrer();
                        BigDecimal libre = disponible.max(BigDecimal.ZERO);
                        BigDecimal physique = stockService.physique(ligne.getArticle(), ligne.getLieu()).max(BigDecimal.ZERO);
                        BigDecimal manque = reste.subtract(physique).max(BigDecimal.ZERO);
                        BigDecimal surReserve = reste.subtract(libre).subtract(manque).max(BigDecimal.ZERO);
                        stockService.reserverSansLimite(ligne.getArticle(), ligne.getLieu(), reste);
                        if (surReserve.signum() > 0) {
                            forces.add(ligne.getArticle().getNom() + " : " + quantiteTexte(surReserve)
                                    + " pris sur le stock reserve");
                        }
                        if (manque.signum() > 0) {
                            forces.add(ligne.getArticle().getNom() + " : " + quantiteTexte(manque)
                                    + " a livrer a l'arrivage");
                        }
                    } else if (surArrivage) {
                        stockService.reserverSansLimite(ligne.getArticle(), ligne.getLieu(), ligne.resteBaseALivrer());
                    } else {
                        stockService.reserver(ligne.getArticle(), ligne.getLieu(), ligne.resteBaseALivrer());
                    }
                }
            } else {
                sortirRecette(ligne, vente, magasin);
            }
        }
        if (!forces.isEmpty()) {
            String texte = String.join(" ; ", forces);
            vente.setStockForce(texte.length() > 500 ? texte.substring(0, 497) + "..." : texte);
        }
        if (resteALivrer) {
            evenements.publishEvent(new VenteAvecResteALivrer(vente));
        }
        return vente;
    }

    private static String quantiteTexte(BigDecimal q) {
        return q.stripTrailingZeros().toPlainString();
    }

    /**
     * Ticket de l'addition d'une table. Les lignes viennent de la commande, a
     * ses prix ; le stock est deja sorti a l'envoi en cuisine et n'est pas
     * touche ici.
     */
    public Vente encaisserAddition(List<LigneVente> lignes, VenteDto.Reglement reglement,
                                   UtilisateurPrincipal caissier, Long commandeId, String tableNom) {
        return enregistrer(lignes, reglement, caissier, commandeId, tableNom, null, null, false);
    }

    /** {@code dateVente} : heure de la vente faite hors ligne (nulle : maintenant). */
    private Vente enregistrer(List<LigneVente> lignes, VenteDto.Reglement reglement, UtilisateurPrincipal caissier,
                              Long commandeId, String tableNom, VenteDto.Compte compte, Instant dateVente,
                              boolean remiseApprouvee) {
        // Pas de vente sans session ouverte par un gerant sur une caisse du vendeur.
        SessionCaisse session = sessionsTravail.exiger(caissier, reglement.sessionId());

        Vente vente = new Vente();
        vente.setSession(session);
        Instant maintenant = Instant.now();
        vente.setDateVente(dateVente == null ? maintenant
                // Hors ligne : l'heure de l'appareil, ramenee dans la session (ni avant son ouverture, ni dans le futur).
                : dateVente.isAfter(maintenant) ? maintenant
                : session.getOuverteLe() != null && dateVente.isBefore(session.getOuverteLe()) ? session.getOuverteLe()
                : dateVente);
        vente.setCaissierNom(caissier.getNomComplet());
        vente.setClientNom(vide(reglement.clientNom()));
        vente.setCommandeId(commandeId);
        vente.setTableNom(tableNom);

        BigDecimal totalBrut = BigDecimal.ZERO;
        for (LigneVente ligne : lignes) {
            vente.ajouter(ligne);
            totalBrut = totalBrut.add(ligne.getTotal());
        }

        BigDecimal remise = Arrondis.francs(reglement.remise());
        if (remise.compareTo(totalBrut) > 0) {
            throw new BusinessException("La remise depasse le total de la commande");
        }
        BigDecimal total = totalBrut.subtract(remise);
        if (!remiseApprouvee) {
            exigerRemiseAutorisee(lignes, remise, caissier);
        }
        vente.setTotalBrut(totalBrut);
        vente.setRemise(remise);
        vente.setTotal(total);

        // Quincaillerie : client a fiche, et vente a credit ou avec acompte.
        BigDecimal aPayer = total;
        ClientPdv client = null;
        if (compte != null && (compte.clientId() != null || compte.credit())) {
            reglagesMateriaux.exiger();
            client = compte.clientId() == null ? null : comptes.client(compte.clientId());
            if (client != null) {
                vente.setClient(client);
                vente.setClientNom(client.getNom());
            }
            if (compte.credit()) {
                if (client == null) {
                    throw new BusinessException("Choisissez le client a qui la vente est faite a credit");
                }
                BigDecimal acompte = Arrondis.francs(compte.acompte());
                vente.setEcheance(comptes.autoriserCredit(client, total, acompte, caissier));
                vente.setResteDu(total.subtract(acompte));
                aPayer = acompte;
            }
        } else if (compte != null && reglagesMateriaux.estMateriaux()
                && reglagesMateriaux.courant().isClientObligatoire()) {
            throw new BusinessException("Choisissez le client : chaque vente doit etre rattachee a une fiche client");
        }
        // Depot du client : il paie tout ou partie de ce qui est du maintenant, sans entrer dans la caisse.
        // Moyen « Compte client » : le depot paie tout ce qui est du maintenant.
        boolean parCompte = reglement.modePaiement() == ModePaiementPdv.COMPTE_CLIENT;
        BigDecimal depot = parCompte ? aPayer
                : compte == null || compte.depot() == null ? BigDecimal.ZERO
                // Au franc inferieur : jamais plus que ce que le client a depose.
                : compte.depot().setScale(0, RoundingMode.DOWN);
        if (parCompte && client == null) {
            throw new BusinessException("Choisissez le client dont le compte paie l'achat");
        }
        if (depot.signum() > 0) {
            if (client == null) {
                throw new BusinessException("Choisissez le client dont le depot paie l'achat");
            }
            if (depot.compareTo(aPayer) > 0) {
                throw new BusinessException("La part payee par le depot depasse ce qui est a payer maintenant");
            }
            depotsClients.exigerSolde(client.getId(), depot);
            vente.setPayeParDepot(depot);
            aPayer = aPayer.subtract(depot);
        }
        if (reglement.modePaiement() == ModePaiementPdv.CHAMBRE) {
            // Sur la chambre : tout part sur la note du sejour, ni credit ni depot.
            if (vente.getResteDu().signum() > 0 || depot.signum() > 0) {
                throw new BusinessException("Une vente sur la chambre ne se fait ni a credit ni avec le depot du client");
            }
            String nom = noteDeChambre.exiger(reglement.sejourId());
            vente.setSejourId(reglement.sejourId());
            if (vente.getClientNom() == null) {
                vente.setClientNom(nom);
            }
        }
        vente.setMontantPaye(aPayer);
        regler(vente, reglement, aPayer);

        vente.setNumero(numerotation.prochainNumero("COM"));
        return repository.save(vente);
    }

    /** Annulation par un gerant : les articles reviennent en stock, le ticket reste consultable. */
    public VenteDto.Ticket annuler(Long id, String motif, UtilisateurPrincipal auteur) {
        Vente vente = charger(id);
        if (vente.getSejourId() != null) {
            noteDeChambre.exigerNoteOuverte(vente.getSejourId());
        }
        if (vente.getStatut() == Vente.Statut.ANNULEE) {
            throw new BusinessException("La commande " + vente.getNumero() + " est deja annulee");
        }
        // Session fermee : ses especes sont comptees et remises ; l'annulation fausserait son rapport.
        if (!vente.getSession().ouverte()) {
            throw new BusinessException("La session " + vente.getSession().getNumero() + " est fermee :"
                    + " la commande " + vente.getNumero() + " ne peut plus etre annulee");
        }
        if (reglementRepository.existeValidePourVente(vente.getId())) {
            throw new BusinessException("Le client a deja verse des reglements sur la commande " + vente.getNumero()
                    + " : annulez-les d'abord depuis son compte");
        }
        if (retoursClients.existsByVenteIdAndStatutIn(vente.getId(), java.util.Set.of(
                tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.VALIDE,
                tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.EN_ATTENTE))) {
            throw new BusinessException("La commande " + vente.getNumero() + " a des retours de marchandise :"
                    + " elle ne peut plus etre annulee");
        }
        if (soldeRepository.existeValidePourVente(vente.getId())) {
            throw new BusinessException("Le reste de la commande " + vente.getNumero()
                    + " a ete solde : annulez d'abord ce solde depuis ses documents");
        }
        vente.setStatut(Vente.Statut.ANNULEE);
        vente.setAnnuleeLe(Instant.now());
        vente.setAnnuleePar(auteur.getNomComplet());
        vente.setMotifAnnulation(vide(motif));
        vente.setResteDu(BigDecimal.ZERO);
        if (vente.getDevisId() != null) {
            evenements.publishEvent(new VenteDeDevisAnnulee(vente.getId(), vente.getDevisId()));
        }
        if (vente.getCommandeId() != null) {
            // Addition d'une table : les plats ont ete servis, seul le reglement est defait.
            evenements.publishEvent(new AdditionAnnulee(vente.getId(), vente.getCommandeId()));
            return VenteDto.Ticket.de(vente);
        }
        // Chaque quantite revient dans le lot d'ou elle avait ete prise, a son cout.
        lotsService.restituerTout(tg.parcauto.api.pointdevente.stock.SortieLot.Source.VENTE, vente.getId());
        boolean multiLieux = lieux.actif();
        // Vente hors ligne : le stock a pu manquer, seul ce qui est reellement sorti doit revenir.
        // Ingredients d'une recette : absents du ticket, seuls leurs mouvements les connaissent.
        boolean parMouvements = recettes.rendreVente(vente.getId()) || multiLieux || vente.isHorsLigne();
        if (parMouvements) {
            // Chaque quantite retourne dans le lieu d'ou elle est reellement sortie.
            stockService.retournerVente(vente.getId(), "Annulation de la commande " + vente.getNumero());
        }
        for (LigneVente ligne : vente.getLignes()) {
            if (ligne.stockSuivi()) {
                // Seul ce qui a ete remis revient en stock ; le reste n'etait que reserve.
                if (!parMouvements && ligne.baseDejaLivree().signum() > 0) {
                    stockService.appliquer(ligne.getArticle(), TypeMouvementStock.RETOUR, ligne.baseDejaLivree(),
                            null, "Annulation de la commande " + vente.getNumero(), vente.getId());
                }
                if (ligne.resteBaseALivrer().signum() > 0) {
                    stockService.liberer(ligne.getArticle(), ligne.getLieu(), ligne.resteBaseALivrer());
                }
            }
        }
        evenements.publishEvent(new VenteAnnulee(vente.getId(), auteur.getNomComplet()));
        return VenteDto.Ticket.de(vente);
    }

    /** Articles vendus et ingredients de leurs recettes : une autre vente des memes attend la fin de celle-ci. */
    private void verrouiller(List<LigneVente> lignes) {
        List<Article> articles = new ArrayList<>(lignes.stream().map(LigneVente::getArticle).toList());
        articles.addAll(recettes.ingredientsDe(articles));
        stockService.verrouiller(articles);
    }

    /** Plat a recette : ses ingredients sortent du stock et font son cout ; renvoie ceux qui manquaient. */
    private List<String> sortirRecette(LigneVente ligne, Vente vente, tg.parcauto.api.pointdevente.lieu.LieuStock magasin) {
        var sortie = recettes.sortir(ligne.getArticle(), ligne.getQuantiteBase(), magasin,
                tg.parcauto.api.pointdevente.stock.SortieLot.Source.VENTE, vente.getId(),
                "Commande " + vente.getNumero(), vente.getId());
        if (sortie == null) {
            return List.of();
        }
        ligne.setPrixAchat(tg.parcauto.api.pointdevente.stock.LotService.unitaire(sortie.cout(), ligne.getQuantite()));
        return sortie.manques();
    }

    @Transactional(readOnly = true)
    public VenteDto.Ticket ticket(Long id) {
        return VenteDto.Ticket.de(charger(id));
    }

    /** Ticket vu par un caissier : seulement s'il a ete encaisse sur sa caisse. */
    @Transactional(readOnly = true)
    public VenteDto.Ticket ticket(Long id, UtilisateurPrincipal utilisateur) {
        Vente vente = charger(id);
        perimetre.exiger(vente.getSession(), utilisateur);
        return VenteDto.Ticket.de(vente);
    }

    /** Vente complete, refusee a un caissier si elle vient d'une autre caisse. */
    @Transactional(readOnly = true)
    public Vente detail(Long id, UtilisateurPrincipal utilisateur) {
        Vente vente = charger(id);
        perimetre.exiger(vente.getSession(), utilisateur);
        return vente;
    }

    /** Vente complete (lignes et session chargees), pour la facture A4. */
    @Transactional(readOnly = true)
    public Vente detail(Long id) {
        return charger(id);
    }

    @Transactional(readOnly = true)
    public Page<VenteDto.Resume> lister(Instant debut, Instant fin, Long sessionId, Boolean enLigne,
                                        Pageable pageable) {
        return lister(debut, fin, sessionId, enLigne, null, null, pageable);
    }

    /**
     * Avec une session, {@code q} filtre sur le numero de commande, le nom ou le
     * telephone du client. Un caissier ne voit que les ventes de ses caisses.
     */
    @Transactional(readOnly = true)
    public Page<VenteDto.Resume> lister(Instant debut, Instant fin, Long sessionId, Boolean enLigne, String q,
                                        UtilisateurPrincipal utilisateur, Pageable pageable) {
        return lister(new FiltreVentes(debut, fin, sessionId, enLigne, null, null, q), utilisateur, pageable);
    }

    /** Filtres de la liste des ventes ; chacun peut etre absent (null). */
    public record FiltreVentes(Instant debut, Instant fin, Long sessionId, Boolean enLigne, ModePaiementPdv mode,
                               String caissier, String q) {

        String recherche() {
            return q == null ? "" : q.trim().toLowerCase();
        }

        String caissierRetenu() {
            return caissier == null ? "" : caissier.trim();
        }
    }

    /** Ventes validees de la liste filtree : nombre, total, reste du ; et les caissiers de la periode. */
    public record TotauxVentes(long nombre, BigDecimal total, BigDecimal resteDu, List<String> caissiers) {
    }

    /** Liste filtree. Un caissier ne voit que les ventes de ses caisses. */
    @Transactional(readOnly = true)
    public Page<VenteDto.Resume> lister(FiltreVentes f, UtilisateurPrincipal utilisateur, Pageable pageable) {
        java.util.Set<Long> caisses = caissesPermises(f, utilisateur);
        return repository.rechercher(f.sessionId(), f.debut(), f.fin(), f.enLigne(), f.mode(), f.caissierRetenu(),
                caisses == null, caisses == null ? List.of(-1L) : caisses, f.recherche(), pageable).map(VenteDto.Resume::de);
    }

    @Transactional(readOnly = true)
    public TotauxVentes totaux(FiltreVentes f, UtilisateurPrincipal utilisateur) {
        java.util.Set<Long> caisses = caissesPermises(f, utilisateur);
        boolean toutes = caisses == null;
        java.util.Collection<Long> liste = toutes ? List.of(-1L) : caisses;
        Object[] t = repository.totaux(f.sessionId(), f.debut(), f.fin(), f.enLigne(), f.mode(), f.caissierRetenu(),
                toutes, liste, f.recherche()).get(0);
        return new TotauxVentes(((Number) t[0]).longValue(), (BigDecimal) t[1], (BigDecimal) t[2],
                repository.caissiers(f.sessionId(), f.debut(), f.fin(), toutes, liste));
    }

    private java.util.Set<Long> caissesPermises(FiltreVentes f, UtilisateurPrincipal utilisateur) {
        if (f.sessionId() != null) {
            perimetre.exigerSession(f.sessionId(), utilisateur);
        }
        return perimetre.caisses(utilisateur);
    }

    /** Ventes d'un client, les plus recentes d'abord. */
    @Transactional(readOnly = true)
    public Page<VenteDto.Resume> duClient(Long clientId, Pageable pageable) {
        reglagesMateriaux.exiger();
        return repository.findByClientIdOrderByDateVenteDesc(clientId, pageable).map(VenteDto.Resume::de);
    }

    /** Annulation du ticket d'une addition : la commande retrouve ses lignes a payer. */
    public record AdditionAnnulee(Long venteId, Long commandeId) {
    }

    /** Annulation d'une vente nee d'un devis : le devis redevient encaissable. */
    public record VenteDeDevisAnnulee(Long venteId, Long devisId) {
    }

    /**
     * Especes : le montant recu couvre ce qui est a payer maintenant (le total,
     * ou l'acompte d'une vente a credit) et la monnaie est calculee. Sinon,
     * paiement exact.
     */
    private void regler(Vente vente, VenteDto.Reglement demande, BigDecimal aPayer) {
        // Hors especes, l'argent n'entre pas dans le tiroir : la reference permet le rapprochement.
        if ((demande.modePaiement() == ModePaiementPdv.MOBILE_MONEY || demande.modePaiement() == ModePaiementPdv.CARTE)
                && aPayer.signum() > 0 && vide(demande.referencePaiement()) == null) {
            throw new BusinessException("Indiquez la reference du paiement " + demande.modePaiement().getLibelle()
                    .toLowerCase() + " (numero de transaction)");
        }
        vente.setModePaiement(demande.modePaiement());
        vente.setReferencePaiement(vide(demande.referencePaiement()));
        if (demande.modePaiement() == ModePaiementPdv.ESPECES) {
            BigDecimal recu = demande.montantRecu() == null ? aPayer : Arrondis.francs(demande.montantRecu());
            if (recu.compareTo(aPayer) < 0) {
                throw new BusinessException("Montant recu insuffisant : il manque "
                        + aPayer.subtract(recu).stripTrailingZeros().toPlainString());
            }
            vente.setMontantRecu(recu);
            vente.setMonnaieRendue(recu.subtract(aPayer));
        } else {
            vente.setMontantRecu(aPayer);
            vente.setMonnaieRendue(BigDecimal.ZERO);
        }
    }

    /**
     * Remise accordee par un caissier, sur chaque produit et sur le ticket entier (lignes
     * et ticket) : plafonnee par le reglage du point de vente. Le gerant et l'administrateur ne sont pas plafonnes.
     */
    private void exigerRemiseAutorisee(List<LigneVente> lignes, BigDecimal remiseTicket, UtilisateurPrincipal caissier) {
        if (caissier == null || tg.parcauto.api.pointdevente.personnel.PersonnelService.gestionnaire(caissier)) {
            return;
        }
        BigDecimal brut = BigDecimal.ZERO;
        BigDecimal remises = remiseTicket;
        for (LigneVente l : lignes) {
            brut = brut.add(l.getTotal()).add(l.getRemise());
            remises = remises.add(l.getRemise());
        }
        if (remises.signum() <= 0 || brut.signum() <= 0) {
            return;
        }
        BigDecimal plafond = reglagesPdv.lire().remiseMaxCaissierPourcent();
        if (plafond == null || plafond.compareTo(BigDecimal.valueOf(100)) >= 0) {
            return;
        }
        // Par produit, toutes lignes confondues : un produit reparti entre plusieurs lieux compte une fois.
        // Par identifiant, pas par nom : deux articles peuvent porter le meme.
        java.util.Map<List<Long>, List<LigneVente>> parProduit = lignes.stream().collect(java.util.stream.Collectors.groupingBy(
                l -> java.util.Arrays.asList(l.getArticle().getId(),
                        l.getConditionnement() == null ? null : l.getConditionnement().getId()),
                java.util.LinkedHashMap::new, java.util.stream.Collectors.toList()));
        parProduit.values().forEach(memes -> exigerSousPlafond("Remise sur " + memes.get(0).getLibelle(),
                memes.stream().map(LigneVente::getRemise).reduce(BigDecimal.ZERO, BigDecimal::add),
                memes.stream().map(l -> l.getTotal().add(l.getRemise())).reduce(BigDecimal.ZERO, BigDecimal::add), plafond));
        exigerSousPlafond("Remise", remises, brut, plafond);
    }

    private static void exigerSousPlafond(String objet, BigDecimal remise, BigDecimal brut, BigDecimal plafond) {
        if (remise.signum() <= 0 || brut.signum() <= 0) {
            return;
        }
        BigDecimal pourcent = remise.multiply(BigDecimal.valueOf(100)).divide(brut, 2, java.math.RoundingMode.HALF_UP);
        if (pourcent.compareTo(plafond) > 0) {
            throw new BusinessException(objet + " de " + pourcent.stripTrailingZeros().toPlainString()
                    + " % : un caissier accorde au plus " + plafond.stripTrailingZeros().toPlainString()
                    + " %. Faites encaisser par le gerant.");
        }
    }

    private Vente charger(Long id) {
        return repository.detail(id).orElseThrow(() -> ResourceNotFoundException.of("Vente", id));
    }

    private static BigDecimal montant(BigDecimal valeur) {
        return valeur == null ? BigDecimal.ZERO.setScale(2) : valeur.setScale(2, RoundingMode.HALF_UP);
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    /** Vente dont une partie reste a remettre au client : ce qu'il emporte fait l'objet d'un premier bon. */
    public record VenteAvecResteALivrer(Vente vente) {
    }

    /** Vente annulee : ses bons de livraison le sont aussi. */
    public record VenteAnnulee(Long venteId, String auteur) {
    }

    /** Ticket encaisse pour une commande de la boutique en ligne. */
    public record VenteEnLigneEncaissee(Long commandeEnLigneId, Long venteId, BigDecimal totalBrut) {
    }
}
