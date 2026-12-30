package tg.parcauto.api.pointdevente.materiaux;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.Arrondis;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Conditionnement;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteDto;
import tg.parcauto.api.pointdevente.vente.VenteService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Devis (factures pro forma) de la quincaillerie.
 * <p>
 * Un devis fige les prix du catalogue au jour de sa creation, avec remises,
 * jusqu'a sa date de validite. Il se modifie tant qu'il est en cours ;
 * accepte, il s'encaisse en une fois a ses prix et devient une vente (le
 * stock sort a ce moment). Expire, il doit etre prolonge avant d'etre encaisse.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DevisService {

    private final tg.parcauto.api.pointdevente.lieu.LieuStockService lieux;

    private final DevisRepository repository;
    private final ArticleRepository articleRepository;
    private final ReglageMateriauxService reglages;
    private final CompteClientService comptes;
    private final VenteService venteService;
    private final NumerotationService numerotation;

    @Transactional(readOnly = true)
    public Page<MateriauxDto.DevisReponse> rechercher(String q, Devis.Statut statut, Long clientId, Pageable pageable) {
        reglages.exiger();
        String motif = q == null ? "" : q.trim().toLowerCase();
        return repository.rechercher(motif, statut, clientId, pageable).map(d -> MateriauxDto.DevisReponse.de(d, false));
    }

    @Transactional(readOnly = true)
    public MateriauxDto.DevisReponse detail(Long id) {
        reglages.exiger();
        return MateriauxDto.DevisReponse.de(charger(id), true);
    }

    /** Devis complet, pour l'impression. */
    @Transactional(readOnly = true)
    public Devis entite(Long id) {
        reglages.exiger();
        return charger(id);
    }

    public MateriauxDto.DevisReponse creer(MateriauxDto.DevisRequete r, UtilisateurPrincipal vendeur) {
        ReglageMateriaux reglage = exigerDevis();
        Devis devis = new Devis();
        devis.setNumero(numerotation.prochainNumero("DEV"));
        devis.setDateDevis(LocalDate.now());
        devis.setVendeurNom(vendeur.getNomComplet());
        devis.setRemiseApprouvee(tg.parcauto.api.pointdevente.personnel.PersonnelService.gestionnaire(vendeur));
        remplir(devis, r, reglage, java.util.Map.of());
        return MateriauxDto.DevisReponse.de(repository.save(devis), true);
    }

    /** Modification complete d'un devis en cours : client, lignes, remise, validite. */
    public MateriauxDto.DevisReponse modifier(Long id, MateriauxDto.DevisRequete r, UtilisateurPrincipal auteur) {
        ReglageMateriaux reglage = exigerDevis();
        Devis devis = enCours(id);
        // Les prix promis au client restent : un article deja au devis garde son prix, meme si le catalogue a change.
        java.util.Map<String, BigDecimal> prixPromis = new java.util.HashMap<>();
        for (LigneDevis l : devis.getLignes()) {
            prixPromis.putIfAbsent(cleLigne(l.getArticle().getId(),
                    l.getConditionnement() == null ? null : l.getConditionnement().getId()), l.getPrixUnitaire());
        }
        devis.setRemiseApprouvee(tg.parcauto.api.pointdevente.personnel.PersonnelService.gestionnaire(auteur));
        devis.getLignes().clear();
        remplir(devis, r, reglage, prixPromis);
        return MateriauxDto.DevisReponse.de(devis, true);
    }

    /** Nouvelle date de validite, pour un devis expire que le client accepte encore. */
    public MateriauxDto.DevisReponse prolonger(Long id, LocalDate jusqua) {
        exigerDevis();
        Devis devis = enCours(id);
        if (jusqua == null || jusqua.isBefore(LocalDate.now())) {
            throw new BusinessException("La nouvelle date de validite doit etre aujourd'hui ou plus tard");
        }
        devis.setValableJusqu(jusqua);
        return MateriauxDto.DevisReponse.de(devis, true);
    }

    public MateriauxDto.DevisReponse annuler(Long id) {
        reglages.exiger();
        Devis devis = enCours(id);
        devis.setStatut(Devis.Statut.ANNULE);
        devis.setAnnuleLe(Instant.now());
        return MateriauxDto.DevisReponse.de(devis, true);
    }

    /**
     * Encaissement du devis accepte : une vente a ses prix, comptant ou a credit
     * pour un client a fiche. Le stock doit suffire a cet instant.
     */
    public VenteDto.Ticket encaisser(Long id, MateriauxDto.EncaissementDevis e, UtilisateurPrincipal caissier) {
        reglages.exiger();
        Devis devis = enCours(id);
        if (devis.expire()) {
            throw new BusinessException("Le devis " + devis.getNumero() + " a expire le " + devis.getValableJusqu()
                    + " : prolongez-le ou refaites-le aux prix du jour");
        }
        List<LigneVente> lignes = new ArrayList<>();
        java.util.Map<String, BigDecimal> emportes = new java.util.HashMap<>();
        if (e.emportes() != null) {
            e.emportes().forEach(x -> emportes.merge(x.articleId() + ":" + x.conditionnementId(), x.quantite(), BigDecimal::add));
        }
        // Lignes reparties entre plusieurs lieux : leurs parts, par produit, dans l'ordre d'envoi.
        java.util.Map<String, java.util.ArrayDeque<Part>> partsParProduit = new java.util.HashMap<>();
        if (e.emportes() != null) {
            for (MateriauxDto.Emporte x : e.emportes()) {
                if (x.quantiteLieu() != null && x.lieuId() != null) {
                    partsParProduit.computeIfAbsent(x.articleId() + ":" + x.conditionnementId(), k -> new java.util.ArrayDeque<>())
                            .add(new Part(x.lieuId(), x.quantiteLieu(), x.quantite().min(x.quantiteLieu())));
                }
            }
        }
        verifierRepartition(devis, partsParProduit);
        for (LigneDevis l : devis.getLignes()) {
            java.util.ArrayDeque<Part> parts = partsParProduit.get(l.getArticle().getId() + ":"
                    + (l.getConditionnement() == null ? null : l.getConditionnement().getId()));
            if (parts != null) {
                lignes.addAll(repartir(l, parts));
                continue;
            }
            LigneVente ligne = venteService.ligne(l.getArticle(), l.getConditionnement(), l.getQuantite(), l.getRemise(),
                    l.getPrixUnitaire());
            if (e.emportes() != null) {
                String cle = l.getArticle().getId() + ":"
                        + (l.getConditionnement() == null ? null : l.getConditionnement().getId());
                BigDecimal disponible = emportes.getOrDefault(cle, BigDecimal.ZERO);
                BigDecimal emporte = disponible.min(l.getQuantite());
                emportes.put(cle, disponible.subtract(emporte));
                venteService.emporter(ligne, emporte);
                e.emportes().stream()
                        .filter(x -> x.lieuId() != null && x.articleId().equals(l.getArticle().getId())
                                && java.util.Objects.equals(x.conditionnementId(),
                                        l.getConditionnement() == null ? null : l.getConditionnement().getId()))
                        .findFirst()
                        .ifPresent(x -> ligne.setLieu(lieux.demande(x.lieuId())));
            }
            lignes.add(ligne);
        }
        VenteDto.Reglement reglement = new VenteDto.Reglement(devis.getRemise(), e.modePaiement(), e.montantRecu(),
                e.referencePaiement(), devis.getClientNom(), e.sessionId());
        VenteDto.Compte compte = new VenteDto.Compte(devis.getClient() == null ? null : devis.getClient().getId(),
                Boolean.TRUE.equals(e.credit()), e.acompte(), e.depot(),
                Boolean.TRUE.equals(e.stockConfirme()), Boolean.TRUE.equals(e.remisesMasquees()));
        Vente vente = venteService.encaisserLignes(lignes, reglement, compte, caissier, devis.getId(),
                devis.isRemiseApprouvee());
        devis.setStatut(Devis.Statut.CONVERTI);
        devis.setVenteId(vente.getId());
        return VenteDto.Ticket.de(vente);
    }

    /** Part restant a placer : lieu, quantite, et ce qui en est emporte tout de suite. */
    private static final class Part {
        final Long lieuId;
        BigDecimal quantite;
        BigDecimal emporte;

        Part(Long lieuId, BigDecimal quantite, BigDecimal emporte) {
            this.lieuId = lieuId;
            this.quantite = quantite;
            this.emporte = emporte;
        }
    }

    /**
     * Par produit reparti : les parts couvrent exactement les lignes du devis de ce produit
     * (un devis peut le contenir deux fois, a deux prix), sans lieu en double pour une ligne.
     */
    private void verifierRepartition(Devis devis, java.util.Map<String, java.util.ArrayDeque<Part>> parts) {
        parts.forEach((cle, file) -> {
            BigDecimal devise = devis.getLignes().stream()
                    .filter(l -> cle.equals(l.getArticle().getId() + ":"
                            + (l.getConditionnement() == null ? null : l.getConditionnement().getId())))
                    .map(LigneDevis::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal reparti = file.stream().map(p -> p.quantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (reparti.compareTo(devise) != 0) {
                String nom = devis.getLignes().stream().filter(l -> cle.startsWith(l.getArticle().getId() + ":"))
                        .findFirst().map(l -> l.getArticle().getNom()).orElse("Un produit");
                throw new BusinessException(nom + " : la repartition entre les lieux ("
                        + reparti.stripTrailingZeros().toPlainString() + ") ne correspond pas a la quantite du devis ("
                        + devise.stripTrailingZeros().toPlainString() + ")");
            }
        });
    }

    /**
     * Ligne du devis retiree dans plusieurs lieux : elle prend les parts dans l'ordre
     * (une part peut se partager entre deux lignes du meme produit), une ligne de vente
     * par lieu, au prix du devis ; la remise de la ligne est partagee au prorata.
     */
    private List<LigneVente> repartir(LigneDevis l, java.util.ArrayDeque<Part> parts) {
        java.util.LinkedHashMap<Long, BigDecimal[]> parLieu = new java.util.LinkedHashMap<>();
        BigDecimal reste = l.getQuantite();
        while (reste.signum() > 0 && !parts.isEmpty()) {
            Part p = parts.peekFirst();
            BigDecimal pris = p.quantite.min(reste);
            BigDecimal emporte = p.emporte.min(pris);
            BigDecimal[] cumul = parLieu.computeIfAbsent(p.lieuId, k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            cumul[0] = cumul[0].add(pris);
            cumul[1] = cumul[1].add(emporte);
            p.quantite = p.quantite.subtract(pris);
            p.emporte = p.emporte.subtract(emporte);
            reste = reste.subtract(pris);
            if (p.quantite.signum() == 0) {
                parts.pollFirst();
            }
        }
        List<LigneVente> lignes = new ArrayList<>();
        BigDecimal remise = l.getRemise() == null ? BigDecimal.ZERO : l.getRemise();
        BigDecimal remiseRestante = remise;
        BigDecimal placee = BigDecimal.ZERO;
        int i = 0;
        for (var entree : parLieu.entrySet()) {
            BigDecimal quantite = entree.getValue()[0];
            // Meme decoupage au franc que accorderParts : la somme des parts redonne la ligne du devis.
            BigDecimal montantPart = Arrondis.francs(l.getPrixUnitaire().multiply(placee.add(quantite)))
                    .subtract(Arrondis.francs(l.getPrixUnitaire().multiply(placee)));
            placee = placee.add(quantite);
            // Au franc et jamais plus que la part : sinon une remise presque totale serait refusee.
            BigDecimal remisePart = (++i == parLieu.size() ? remiseRestante
                    : remise.multiply(quantite).divide(l.getQuantite(), 0, RoundingMode.HALF_UP))
                    .min(remiseRestante).min(montantPart);
            remiseRestante = remiseRestante.subtract(remisePart);
            LigneVente ligne = venteService.ligne(l.getArticle(), l.getConditionnement(), quantite, remisePart,
                    l.getPrixUnitaire());
            ligne.setLieu(lieux.demande(entree.getKey()));
            venteService.emporter(ligne, entree.getValue()[1]);
            lignes.add(ligne);
        }
        VenteService.accorderParts(lignes);
        return lignes;
    }

    /** La vente nee du devis est annulee : le devis redevient encaissable. */
    @EventListener
    public void venteAnnulee(VenteService.VenteDeDevisAnnulee evenement) {
        repository.findById(evenement.devisId())
                .filter(d -> d.getStatut() == Devis.Statut.CONVERTI && evenement.venteId().equals(d.getVenteId()))
                .ifPresent(d -> {
                    d.setStatut(Devis.Statut.EN_COURS);
                    d.setVenteId(null);
                });
    }

    // --------------------------------------------------------------- interne

    private ReglageMateriaux exigerDevis() {
        ReglageMateriaux reglage = reglages.exiger();
        if (!reglage.isDevisActif()) {
            throw new BusinessException("Les devis sont desactives dans les reglages");
        }
        return reglage;
    }

    private static String cleLigne(Long articleId, Long conditionnementId) {
        return articleId + ":" + conditionnementId;
    }

    private void remplir(Devis devis, MateriauxDto.DevisRequete r, ReglageMateriaux reglage,
                         java.util.Map<String, BigDecimal> prixPromis) {
        ClientPdv client = r.clientId() == null ? null : comptes.client(r.clientId());
        String nom = client != null ? client.getNom() : vide(r.clientNom());
        if (nom == null) {
            throw new BusinessException("Indiquez le client du devis");
        }
        devis.setClient(client);
        devis.setClientNom(nom);
        devis.setNote(vide(r.note()));
        LocalDate validite = r.valableJusqu() != null ? r.valableJusqu()
                : devis.getDateDevis().plusDays(reglage.getDevisValiditeJours());
        if (validite.isBefore(devis.getDateDevis())) {
            throw new BusinessException("La date de validite precede la date du devis");
        }
        devis.setValableJusqu(validite);

        BigDecimal totalBrut = BigDecimal.ZERO;
        for (MateriauxDto.LigneDevisRequete demande : r.lignes()) {
            Article article = articleRepository.findById(demande.articleId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Article", demande.articleId()));
            Conditionnement conditionnement = demande.conditionnementId() == null ? null
                    : venteService.conditionnement(article, demande.conditionnementId());
            // Memes regles de prix et de remise qu'en caisse ; le devis garde le prix ainsi fixe.
            BigDecimal promis = prixPromis.get(cleLigne(article.getId(), conditionnement == null ? null : conditionnement.getId()));
            LigneVente modele = venteService.ligne(article, conditionnement, demande.quantite(), demande.remise(), promis);
            LigneDevis ligne = new LigneDevis();
            ligne.setArticle(article);
            ligne.setConditionnement(conditionnement);
            ligne.setLibelle(modele.getLibelle());
            ligne.setPrixUnitaire(modele.getPrixUnitaire());
            ligne.setQuantite(modele.getQuantite());
            ligne.setRemise(modele.getRemise());
            ligne.setTotal(modele.getTotal());
            devis.ajouter(ligne);
            totalBrut = totalBrut.add(ligne.getTotal());
        }
        BigDecimal remise = Arrondis.francs(r.remise());
        if (remise.compareTo(totalBrut) > 0) {
            throw new BusinessException("La remise depasse le total du devis");
        }
        devis.setTotalBrut(totalBrut);
        devis.setRemise(remise);
        devis.setTotal(totalBrut.subtract(remise));
    }

    private Devis enCours(Long id) {
        Devis devis = charger(id);
        if (devis.getStatut() != Devis.Statut.EN_COURS) {
            throw new BusinessException("Le devis " + devis.getNumero() + " est "
                    + (devis.getStatut() == Devis.Statut.CONVERTI ? "deja transforme en vente" : "annule"));
        }
        return devis;
    }

    private Devis charger(Long id) {
        return repository.detail(id).orElseThrow(() -> ResourceNotFoundException.of("Devis", id));
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }
}
