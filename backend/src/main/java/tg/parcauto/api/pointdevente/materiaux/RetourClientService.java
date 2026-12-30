package tg.parcauto.api.pointdevente.materiaux;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.lieu.LieuStockService;
import tg.parcauto.api.pointdevente.stock.LotService;
import tg.parcauto.api.pointdevente.stock.SortieLot;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteRepository;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Retours de marchandise pour echange (Commerce general), deja livree ou encore a livrer.
 * <p>
 * Le caissier saisit le retour depuis la vente : rien ne bouge tant que le gerant
 * (ou l'administrateur) ne l'a pas valide ; saisi par un gerant, il est valide
 * aussitot. A la validation, la vente est corrigee (ses lignes ne portent plus que
 * ce que le client garde), la marchandise en bon etat revient en stock et dans ses
 * lots, celle abimee sort en perte, et celle qui n'etait pas encore livree n'est plus
 * reservee au client ; la valeur diminue d'abord ce que le client doit
 * sur la vente, le reste devient un avoir sur son compte client.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RetourClientService {

    private final RetourClientRepository repository;
    private final VenteRepository ventes;
    private final ClientPdvRepository clients;
    private final ReglageMateriauxService reglages;
    private final StockService stockService;
    private final LotService lots;
    private final LieuStockService lieux;
    private final NumerotationService numerotation;
    /** Un caissier ne voit que les ventes, et donc les retours, de ses caisses. */
    private final tg.parcauto.api.pointdevente.caisse.PerimetreCaisse perimetre;

    // ------------------------------------------------------------------ dto

    public record LigneDemande(@NotNull Long ligneId, @NotNull @Positive BigDecimal quantite,
                               LigneRetourClient.Etat etat,
                               /** Part de la ligne pas encore remise au client ; absent : ce qu'il a recu. */
                               Boolean nonLivre) {
    }

    public record Demande(@NotNull Long venteId,
                          /** Fiche du client si la vente n'en a pas (avoir sur son compte). */
                          Long clientId,
                          /** Lieu ou la marchandise revient (entrepots) ; absent : celui de chaque ligne. */
                          Long lieuId,
                          @NotBlank @Size(max = 255) String motif,
                          @NotEmpty @Size(max = 200) List<@Valid LigneDemande> lignes) {
    }

    public record Refus(@NotBlank @Size(max = 255) String motif) {
    }

    /**
     * Ligne de la vente telle que proposee au retour : ce qui peut encore etre rendu. Une ligne
     * livree en partie est proposee deux fois : ce que le client a recu, et ce qui reste a livrer.
     */
    public record LigneRetournable(Long ligneId, Long articleId, String libelle, String unite, BigDecimal quantite,
                                   BigDecimal livree, BigDecimal enAttente, BigDecimal retournable,
                                   BigDecimal prixNet, boolean nonLivre) {
    }

    /** Vente retrouvee pour un retour, avec ses lignes et le delai d'echange. */
    public record VenteRetournable(Long venteId, String numero, Instant dateVente, Long clientId, String clientNom,
                                   BigDecimal total, BigDecimal resteDu, int delaiJours, Instant limite,
                                   boolean horsDelai, List<LigneRetournable> lignes) {
    }

    public record LigneReponse(Long ligneVenteId, String libelle, String unite, BigDecimal quantite,
                               LigneRetourClient.Etat etat, BigDecimal total, boolean nonLivre) {
    }

    public record Reponse(Long id, String numero, Long venteId, String venteNumero, Instant dateVente,
                          Long clientId, String clientNom, String lieuNom, Instant dateRetour, String auteurNom,
                          String motif, BigDecimal montantBrut, BigDecimal montant, BigDecimal montantDeduit,
                          BigDecimal montantAvoir, RetourClient.Statut statut, String traitePar, Instant traiteLe,
                          String motifRefus, List<LigneReponse> lignes) {

        static Reponse de(RetourClient r) {
            return new Reponse(r.getId(), r.getNumero(), r.getVente().getId(), r.getVente().getNumero(),
                    r.getVente().getDateVente(), r.getClient().getId(), r.getClient().getNom(),
                    r.getLieu() == null ? null : r.getLieu().getNom(), r.getDateRetour(), r.getAuteurNom(), r.getMotif(),
                    r.getMontantBrut(), r.getMontant(), r.getMontantDeduit(), r.getMontantAvoir(), r.getStatut(),
                    r.getTraitePar(), r.getTraiteLe(), r.getMotifRefus(),
                    r.getLignes().stream().map(l -> new LigneReponse(l.getLigneVente().getId(), l.getLigneVente().getLibelle(),
                            unite(l.getLigneVente()), l.getQuantite(), l.getEtat(), l.getTotal(), l.isNonLivre())).toList());
        }
    }

    // ------------------------------------------------------------- lecture

    /** La vente et ce qui peut en etre rendu : livre ou a livrer, moins ce qui attend deja une validation. */
    @Transactional(readOnly = true)
    public VenteRetournable venteRetournable(String numero, UtilisateurPrincipal utilisateur) {
        ReglageMateriaux reglage = reglages.exiger();
        Vente v = ventes.findByNumero(numero.trim())
                .flatMap(x -> ventes.detail(x.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Vente introuvable : " + numero));
        perimetre.exiger(v.getSession(), utilisateur);
        if (v.getStatut() != Vente.Statut.VALIDEE) {
            throw new BusinessException("La vente " + v.getNumero() + " est annulee");
        }
        List<LigneRetournable> lignes = new ArrayList<>();
        for (LigneVente l : v.getLignes()) {
            for (boolean nonLivre : new boolean[]{false, true}) {
                BigDecimal part = part(l, nonLivre);
                if (part.signum() <= 0) {
                    continue;
                }
                BigDecimal attente = repository.enAttentePourLigne(l.getId(), nonLivre);
                lignes.add(new LigneRetournable(l.getId(), l.getArticle().getId(), l.getLibelle(), unite(l), l.getQuantite(),
                        part, attente, part.subtract(attente).max(BigDecimal.ZERO), prixNet(v, l), nonLivre));
            }
        }
        Instant limite = limite(v, reglage);
        return new VenteRetournable(v.getId(), v.getNumero(), v.getDateVente(),
                v.getClient() == null ? null : v.getClient().getId(), v.getClient() == null ? v.getClientNom() : v.getClient().getNom(),
                v.getTotal(), v.getResteDu(), reglage.getDelaiEchangeJours(), limite,
                limite != null && Instant.now().isAfter(limite), lignes);
    }

    @Transactional(readOnly = true)
    public Page<Reponse> liste(RetourClient.Statut statut, Pageable pageable, UtilisateurPrincipal utilisateur) {
        reglages.exiger();
        Set<Long> caisses = perimetre.caisses(utilisateur);
        if (caisses != null) {
            return repository.parCaisses(caisses, statut, pageable).map(Reponse::de);
        }
        return (statut == null ? repository.findAllByOrderByDateRetourDescIdDesc(pageable)
                : repository.findByStatutOrderByDateRetourDescIdDesc(statut, pageable)).map(Reponse::de);
    }

    @Transactional(readOnly = true)
    public Reponse detail(Long id, UtilisateurPrincipal utilisateur) {
        reglages.exiger();
        RetourClient r = charger(id);
        perimetre.exiger(r.getVente().getSession(), utilisateur);
        return Reponse.de(r);
    }

    @Transactional(readOnly = true)
    public List<Reponse> deLaVente(Long venteId, UtilisateurPrincipal utilisateur) {
        reglages.exiger();
        ventes.findById(venteId).ifPresent(v -> perimetre.exiger(v.getSession(), utilisateur));
        return repository.findByVenteIdOrderByDateRetourDescIdDesc(venteId).stream().map(Reponse::de).toList();
    }

    /** Retours qui attendent le gerant (notifications). */
    @Transactional(readOnly = true)
    public List<RetourClient> enAttente() {
        return reglages.estMateriaux() ? repository.findByStatutOrderByDateRetourAsc(RetourClient.Statut.EN_ATTENTE)
                : List.of();
    }

    // -------------------------------------------------------------- saisie

    /** Le caissier saisit le retour ; un gerant ou un administrateur le valide aussitot. */
    public Reponse creer(Demande d, UtilisateurPrincipal auteur) {
        ReglageMateriaux reglage = reglages.exiger();
        Vente v = ventes.detail(d.venteId()).orElseThrow(() -> ResourceNotFoundException.of("Vente", d.venteId()));
        perimetre.exiger(v.getSession(), auteur);
        if (v.getStatut() != Vente.Statut.VALIDEE) {
            throw new BusinessException("La vente " + v.getNumero() + " est annulee");
        }
        if (v.getSejourId() != null) {
            // Vente sur une chambre : le retour baisserait la note ET creerait un avoir.
            throw new BusinessException("La vente " + v.getNumero() + " est sur la note d'une chambre : annulez-la et refaites-la"
                    + " plutot qu'un retour");
        }
        Instant limite = limite(v, reglage);
        if (limite != null && Instant.now().isAfter(limite)) {
            throw new BusinessException("La vente " + v.getNumero() + " date de plus de " + reglage.getDelaiEchangeJours()
                    + " jours : le delai d'echange est depasse");
        }
        ClientPdv client = v.getClient();
        if (client == null) {
            if (d.clientId() == null) {
                throw new BusinessException("Choisissez la fiche du client : l'avoir du retour va sur son compte");
            }
            client = clients.findById(d.clientId()).orElseThrow(() -> ResourceNotFoundException.of("Client", d.clientId()));
        }
        RetourClient r = new RetourClient();
        r.setVente(v);
        r.setClient(client);
        r.setLieu(lieux.demande(d.lieuId()));
        r.setDateRetour(Instant.now());
        r.setAuteurId(auteur.getId());
        r.setAuteurNom(auteur.getNomComplet());
        r.setMotif(d.motif().trim());

        Set<String> vues = new HashSet<>();
        BigDecimal brut = BigDecimal.ZERO;
        for (LigneDemande saisie : d.lignes()) {
            boolean nonLivre = Boolean.TRUE.equals(saisie.nonLivre());
            if (!vues.add(saisie.ligneId() + "/" + nonLivre)) {
                throw new BusinessException("Une meme ligne de la vente est rendue deux fois");
            }
            LigneVente ligne = ligne(v, saisie.ligneId());
            BigDecimal possible = part(ligne, nonLivre).subtract(repository.enAttentePourLigne(ligne.getId(), nonLivre));
            BigDecimal rendue = tg.parcauto.api.common.Arrondis.quantite(saisie.quantite(), ligne.getLibelle());
            if (rendue.compareTo(possible) > 0) {
                throw new BusinessException(ligne.getLibelle() + " : " + texte(possible.max(BigDecimal.ZERO))
                        + " au plus peut etre rendu (" + (nonLivre ? "reste a livrer" : "livre au client")
                        + ", moins les retours en attente)");
            }
            LigneRetourClient l = new LigneRetourClient();
            l.setLigneVente(ligne);
            l.setQuantite(rendue);
            l.setNonLivre(nonLivre);
            // Jamais sortie du magasin : le client ne peut pas l'avoir abimee.
            l.setEtat(saisie.etat() == null || nonLivre ? LigneRetourClient.Etat.BON : saisie.etat());
            valoriser(ligne, l);
            brut = brut.add(l.getTotal());
            r.ajouter(l);
        }
        r.setMontantBrut(brut);
        r.setMontant(net(v, brut));
        r.setNumero(numerotation.prochainNumero("RET"));
        repository.save(r);
        if (CompteClientService.estGestionnaire(auteur)) {
            appliquer(r, auteur);
        }
        return Reponse.de(r);
    }

    // ---------------------------------------------------------- validation

    public Reponse valider(Long id, UtilisateurPrincipal gerant) {
        reglages.exiger();
        RetourClient r = enAttente(id);
        appliquer(r, gerant);
        return Reponse.de(r);
    }

    public Reponse refuser(Long id, String motif, UtilisateurPrincipal gerant) {
        reglages.exiger();
        RetourClient r = enAttente(id);
        r.setStatut(RetourClient.Statut.REFUSE);
        r.setTraitePar(gerant.getNomComplet());
        r.setTraiteLe(Instant.now());
        r.setMotifRefus(motif.trim());
        return Reponse.de(r);
    }

    /** Retour saisi par erreur, retire par son auteur (ou un gerant) tant qu'il n'est pas valide. */
    public Reponse annuler(Long id, UtilisateurPrincipal auteur) {
        reglages.exiger();
        RetourClient r = enAttente(id);
        if (!r.getAuteurId().equals(auteur.getId()) && !CompteClientService.estGestionnaire(auteur)) {
            throw new AccessDeniedException("Seul l'auteur du retour ou un gerant peut le retirer");
        }
        r.setStatut(RetourClient.Statut.ANNULE);
        r.setTraitePar(auteur.getNomComplet());
        r.setTraiteLe(Instant.now());
        return Reponse.de(r);
    }

    /**
     * Corrige la vente, remet la marchandise (ou la sort en perte) et verse la valeur :
     * d'abord sur ce que le client doit, le reste en avoir sur son compte. Les montants
     * sont recalcules sur la vente telle qu'elle est maintenant.
     */
    private void appliquer(RetourClient r, UtilisateurPrincipal validateur) {
        Vente v = ventes.detail(r.getVente().getId()).orElseThrow();
        if (v.getStatut() != Vente.Statut.VALIDEE) {
            throw new BusinessException("La vente " + v.getNumero() + " a ete annulee entre-temps : refusez ce retour");
        }
        if (v.getSejourId() != null) {
            // Vente sur une chambre : le retour baisserait la note ET creerait un avoir.
            throw new BusinessException("La vente " + v.getNumero() + " est sur la note d'une chambre : annulez-la et refaites-la"
                    + " plutot qu'un retour");
        }
        BigDecimal brut = BigDecimal.ZERO;
        for (LigneRetourClient l : r.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            BigDecimal part = part(ligne, l.isNonLivre());
            if (l.getQuantite().compareTo(part) > 0) {
                throw new BusinessException(ligne.getLibelle() + " : il ne reste que " + texte(part)
                        + (l.isNonLivre() ? " a livrer" : " livre(s)") + " sur la vente, le retour ne peut plus etre valide tel quel");
            }
            valoriser(ligne, l);
            // Cout d'une unite de base, si la quantite rendue n'a plus de lot connu.
            BigDecimal coutBase = ligne.getPrixAchat() == null || ligne.getQuantiteBase().signum() == 0 ? null
                    : ligne.getPrixAchat().multiply(ligne.getQuantite())
                            .divide(ligne.getQuantiteBase(), 6, RoundingMode.HALF_UP);
            BigDecimal base = l.isNonLivre() ? ligne.solder(l.getQuantite()) : ligne.rendreLivre(l.getQuantite());
            l.setQuantiteBase(base);
            ligne.setRemise(ligne.getRemise().subtract(l.getRemise()));
            ligne.setTotal(ligne.getTotal().subtract(l.getTotal()));
            if (l.isNonLivre()) {
                // Rien ne rentre : la marchandise reservee au client redevient a vendre, dans ses lots.
                stockService.liberer(ligne.getArticle(), ligne.getLieu(), base);
                if (ligne.stockSuivi()) {
                    lots.restituer(ligne.getArticle(), base, SortieLot.Source.VENTE, v.getId(), coutBase);
                }
            } else if (ligne.stockSuivi() && base.signum() > 0) {
                var lieu = r.getLieu() != null ? r.getLieu() : ligne.getLieu();
                String motif = "Retour " + r.getNumero() + " (vente " + v.getNumero() + ")";
                if (l.getEtat() == LigneRetourClient.Etat.ABIME) {
                    // Perte au cout de la vente, sans passer par les lots (ni ceux de la vente, ni les plus anciens).
                    stockService.retourClientAbime(ligne.getArticle(), lieu, base, coutBase, motif,
                            "Rendu abime : retour " + r.getNumero() + " (vente " + v.getNumero() + ")", v.getId());
                } else {
                    stockService.retourClient(ligne.getArticle(), lieu, base, coutBase, motif, v.getId());
                }
            }
            brut = brut.add(l.getTotal());
        }
        BigDecimal net = net(v, brut);
        v.setTotalBrut(v.getTotalBrut().subtract(brut));
        v.setRemise(v.getRemise().subtract(brut.subtract(net)).max(BigDecimal.ZERO));
        v.setTotal(v.getTotal().subtract(net));
        BigDecimal deduit = net.min(v.getResteDu());
        v.setResteDu(v.getResteDu().subtract(deduit));
        r.setMontantBrut(brut);
        r.setMontant(net);
        r.setMontantDeduit(deduit);
        r.setMontantAvoir(net.subtract(deduit));
        r.setStatut(RetourClient.Statut.VALIDE);
        r.setTraitePar(validateur.getNomComplet());
        r.setTraiteLe(Instant.now());
        lieux.actualiserBons(v);
    }

    // ------------------------------------------------------------- outils

    /** Quantite de la ligne deja remise au client, ou qu'il reste a lui livrer. */
    private static BigDecimal part(LigneVente ligne, boolean nonLivre) {
        if (nonLivre) {
            return ligne.resteALivrer();
        }
        return ligne.getQuantiteLivree() == null ? ligne.getQuantite() : ligne.getQuantiteLivree();
    }

    /** Remise et valeur de la quantite rendue, au prorata de la ligne (toute la ligne : ses montants exacts). */
    private static void valoriser(LigneVente ligne, LigneRetourClient l) {
        boolean toute = l.getQuantite().compareTo(ligne.getQuantite()) == 0;
        BigDecimal remise = toute ? ligne.getRemise() : ligne.getRemise().multiply(l.getQuantite())
                .divide(ligne.getQuantite(), 0, RoundingMode.HALF_UP).min(ligne.getRemise());
        BigDecimal total = toute ? ligne.getTotal()
                : tg.parcauto.api.common.Arrondis.francs(ligne.getPrixUnitaire().multiply(l.getQuantite())).subtract(remise)
                        .max(BigDecimal.ZERO).min(ligne.getTotal());
        l.setRemise(remise);
        l.setTotal(total);
    }

    /** La remise globale de la vente s'applique aussi a ce qui est rendu. */
    private static BigDecimal net(Vente v, BigDecimal brut) {
        if (v.getTotalBrut().signum() == 0) {
            return brut;
        }
        return brut.compareTo(v.getTotalBrut()) == 0 ? v.getTotal()
                : brut.multiply(v.getTotal()).divide(v.getTotalBrut(), 0, RoundingMode.HALF_UP).min(v.getTotal());
    }

    /** Prix unitaire reellement paye : remises de ligne et globale deduites. */
    private static BigDecimal prixNet(Vente v, LigneVente l) {
        if (l.getQuantite().signum() == 0 || v.getTotalBrut().signum() == 0) {
            return BigDecimal.ZERO;
        }
        // Sans arrondi au franc : c'est la valeur du retour, quantite comprise, qui l'est.
        return l.getTotal().multiply(v.getTotal())
                .divide(v.getTotalBrut().multiply(l.getQuantite()), 6, RoundingMode.HALF_UP);
    }

    private static Instant limite(Vente v, ReglageMateriaux reglage) {
        int jours = reglage.getDelaiEchangeJours();
        return jours <= 0 ? null : v.getDateVente().plus(Duration.ofDays(jours));
    }

    private static LigneVente ligne(Vente v, Long ligneId) {
        return v.getLignes().stream().filter(l -> l.getId().equals(ligneId)).findFirst()
                .orElseThrow(() -> new BusinessException("Cette ligne n'appartient pas a la vente " + v.getNumero()));
    }

    private RetourClient charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Retour", id));
    }

    private RetourClient enAttente(Long id) {
        RetourClient r = charger(id);
        if (r.getStatut() != RetourClient.Statut.EN_ATTENTE) {
            throw new BusinessException("Le retour " + r.getNumero() + " n'attend pas de decision");
        }
        return r;
    }

    static String unite(LigneVente l) {
        return l.getConditionnement() != null ? l.getConditionnement().getNom() : l.getArticle().getUnite();
    }

    private static String texte(BigDecimal q) {
        return q.stripTrailingZeros().toPlainString();
    }
}
