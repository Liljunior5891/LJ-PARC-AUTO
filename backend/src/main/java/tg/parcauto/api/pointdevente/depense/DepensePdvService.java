package tg.parcauto.api.pointdevente.depense;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.CircuitDepensesCaisse;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.pointdevente.fournisseur.Fournisseur;
import tg.parcauto.api.pointdevente.fournisseur.FournisseurRepository;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/**
 * Depenses du point de vente : saisie (caisse, coffre, banque ou fonds de reserve),
 * modification et annulation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DepensePdvService {

    /** Demandes au fonds de reserve en attente, au plus, par gerant. */
    static final int DEMANDES_FONDS_MAX = 3;
    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final DepensePdvRepository repository;
    private final DepenseRecurrenteRepository recurrenteRepository;
    private final FournisseurRepository fournisseurRepository;
    private final CaisseService caisseService;
    private final NumerotationService numerotation;
    private final tg.parcauto.api.pointdevente.tresorerie.CoffreService soldesCoffre;
    private final CircuitDepensesCaisse circuit;
    private final tg.parcauto.api.pointdevente.reserve.FondsReserveService fondsReserve;
    private final CategorieDepensePdvService categoriesDepense;

    public record Requete(
            @NotNull Long categorieId,
            @NotBlank @Size(max = 150) String libelle,
            @Size(max = 150) String beneficiaire,
            Long fournisseurId,
            @NotNull @Positive BigDecimal montant,
            LocalDate dateDepense,
            @NotNull ModeSortie mode,
            /** Session de caisse ouverte, obligatoire pour le mode CAISSE. */
            Long sessionId,
            @Size(max = 80) String reference,
            @Size(max = 500) String note,
            /** Modele recurrent et mois regle (AAAA-MM), pour payer un loyer ou un salaire du mois. */
            Long recurrenteId,
            @Size(max = 7) String periode) {
    }

    /** Ce qui peut changer apres coup ; le montant et le moyen de paiement, eux, passent par une annulation. */
    public record Modification(
            @NotNull Long categorieId,
            @NotBlank @Size(max = 150) String libelle,
            @Size(max = 150) String beneficiaire,
            Long fournisseurId,
            LocalDate dateDepense,
            @Size(max = 80) String reference,
            @Size(max = 500) String note) {
    }

    public record Reponse(Long id, String numero, Long categorieId, String categorieNom, String categorieIcone,
                          String libelle, String beneficiaire, Long fournisseurId, String fournisseurNom,
                          BigDecimal montant, LocalDate dateDepense, ModeSortie mode, String modeLibelle,
                          String reference, String sessionNumero, String caisseNom, Long recurrenteId,
                          String periode, String note, boolean justificatif, String justificatifNom,
                          String auteurNom, Instant creeLe, DepensePdv.Statut statut, Instant annuleeLe,
                          String annuleePar, String motifAnnulation,
                          /** Circuit de validation des depenses de caisse. */
                          String viseePar, Instant viseeLe, String approuveePar, Instant approuveeLe,
                          String refuseePar, Instant refuseeLe, String motifRefus,
                          /** Version vue a l'ecran : l'approbation la renvoie, une depense changee entre-temps est refusee. */
                          Integer version) {

        static Reponse de(DepensePdv d) {
            return new Reponse(d.getId(), d.getNumero(), d.getCategorie().getId(), d.getCategorie().getNom(),
                    d.getCategorie().getIcone(), d.getLibelle(), d.getBeneficiaire(),
                    d.getFournisseur() == null ? null : d.getFournisseur().getId(),
                    d.getFournisseur() == null ? null : d.getFournisseur().getNom(),
                    d.getMontant(), d.getDateDepense(), d.getMode(), d.getMode().getLibelle(), d.getReference(),
                    d.getSession() == null ? null : d.getSession().getNumero(),
                    d.getSession() == null ? null : d.getSession().getCaisse().getNom(),
                    d.getRecurrente() == null ? null : d.getRecurrente().getId(), d.getPeriode(), d.getNote(),
                    d.getJustificatifChemin() != null, d.getJustificatifNom(), d.getAuteurNom(), d.getCreeLe(),
                    d.getStatut(), d.getAnnuleeLe(), d.getAnnuleePar(), d.getMotifAnnulation(),
                    d.getViseePar(), d.getViseeLe(), d.getApprouveePar(), d.getApprouveeLe(),
                    d.getRefuseePar(), d.getRefuseeLe(), d.getMotifRefus(), d.getVersion());
        }
    }

    public record MotifAnnulation(@NotBlank @Size(max = 255) String motif) {
    }

    @Transactional(readOnly = true)
    public Page<Reponse> rechercher(LocalDate debut, LocalDate fin, Long categorieId, ModeSortie mode,
                                    DepensePdv.Statut statut, String q, int page, int size) {
        LocalDate[] p = SyntheseDepensePdvService.periode(debut, fin);
        return repository.rechercher(p[0], p[1], categorieId, mode, statut, motif(q),
                PageRequest.of(page, Math.max(1, Math.min(size, 200)))).map(Reponse::de);
    }

    @Transactional(readOnly = true)
    public Reponse parId(Long id) {
        return Reponse.de(charger(id));
    }

    public Reponse creer(Requete r, UtilisateurPrincipal auteur) {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        LocalDate date = r.dateDepense() == null ? aujourdhui : r.dateDepense();
        if (date.isAfter(aujourdhui)) {
            throw new BusinessException("La date de la depense ne peut pas etre dans le futur");
        }
        CategorieDepensePdv categorie = categoriesDepense.categorieActive(r.categorieId());
        DepensePdv d = new DepensePdv();
        d.setNumero(numerotation.prochainNumero("DEP"));
        d.setCategorie(categorie);
        d.setLibelle(r.libelle().trim());
        d.setBeneficiaire(vide(r.beneficiaire()));
        d.setFournisseur(fournisseur(r.fournisseurId()));
        d.setMontant(r.montant().setScale(2, RoundingMode.HALF_UP));
        d.setDateDepense(date);
        d.setMode(r.mode());
        d.setReference(vide(r.reference()));
        d.setNote(vide(r.note()));
        d.setAuteurNom(auteur.getNomComplet());
        if (r.recurrenteId() != null) {
            DepenseRecurrente modele = recurrenteRepository.findById(r.recurrenteId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Depense recurrente", r.recurrenteId()));
            String periode = r.periode() == null || r.periode().isBlank()
                    ? YearMonth.from(date).toString() : YearMonth.parse(r.periode().trim()).toString();
            if (repository.moisDejaPaye(modele.getId(), periode)) {
                throw new BusinessException(modele.getLibelle() + " est deja paye pour " + DepenseRecurrentePdvService.libelleMois(YearMonth.parse(periode)));
            }
            d.setRecurrente(modele);
            d.setPeriode(periode);
        }
        if (!r.mode().propose()) {
            throw new BusinessException("Choisissez la caisse, le coffre ou la banque");
        }
        if (r.mode() == ModeSortie.RESERVE) {
            // Payee par le fonds de reserve : directe pour l'administrateur ; celle du
            // gerant attend l'administrateur, le montant restant reserve d'ici la.
            if (!CircuitDepensesCaisse.administrateur(auteur) && !CircuitDepensesCaisse.gerant(auteur)) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Seuls l'administrateur et le gerant paient par le fonds de reserve");
            }
            if (!CircuitDepensesCaisse.administrateur(auteur) && repository.countByModeAndStatutInAndAuteurNom(
                    ModeSortie.RESERVE, List.of(DepensePdv.Statut.ATTENTE_GERANT, DepensePdv.Statut.ATTENTE_ADMIN),
                    auteur.getNomComplet()) >= DEMANDES_FONDS_MAX) {
                // Des demandes sans limite reserveraient tout le fonds et bloqueraient l'administrateur.
                throw new BusinessException("Vous avez deja " + DEMANDES_FONDS_MAX + " depenses par le fonds de reserve en "
                        + "attente de l'administrateur : attendez sa decision avant d'en demander une autre");
            }
            fondsReserve.exigerDisponible(d.getMontant(), null);
            // L'argent sort du fonds aujourd'hui : une date passee placerait la depense avant le
            // versement qui la finance.
            d.setDateDepense(LocalDate.now(FUSEAU));
            if (!CircuitDepensesCaisse.administrateur(auteur)) {
                d.setStatut(DepensePdv.Statut.ATTENTE_ADMIN);
                d.setViseePar(auteur.getNomComplet());
                d.setViseeLe(Instant.now());
            }
        }
        if (r.mode() == ModeSortie.COFFRE) {
            d.setCoffreId(soldesCoffre.exigerCoffre(auteur, d.getMontant()));
        }
        if (r.mode() == ModeSortie.CAISSE) {
            if (r.sessionId() == null) {
                throw new BusinessException("Choisissez la caisse ouverte d'ou sortent les especes");
            }
            CircuitDepensesCaisse.Etape etape = circuit.etapeInitiale(auteur);
            if (etape == CircuitDepensesCaisse.Etape.DIRECTE) {
                MouvementCaisse sortie = caisseService.sortie(r.sessionId(), d.getMontant(), motifSortie(d), auteur);
                d.setSession(sortie.getSession());
                d.setMouvementCaisse(sortie);
            } else {
                // Rien ne sort du tiroir avant l'approbation de l'administrateur.
                d.setSession(caisseService.controlerSortie(r.sessionId(), d.getMontant(), auteur));
                if (etape == CircuitDepensesCaisse.Etape.ADMIN) {
                    d.setStatut(DepensePdv.Statut.ATTENTE_ADMIN);
                    d.setViseePar(auteur.getNomComplet());
                    d.setViseeLe(Instant.now());
                } else {
                    d.setStatut(DepensePdv.Statut.ATTENTE_GERANT);
                }
            }
        }
        return Reponse.de(repository.saveAndFlush(d));
    }

    public Reponse modifier(Long id, Modification r, UtilisateurPrincipal u) {
        DepensePdv d = chargerValide(id);
        exigerAdminSiFonds(d, u, "modifier");
        // Une depense du fonds garde la date de sa sortie du fonds.
        LocalDate date = r.dateDepense() == null || d.getMode() == ModeSortie.RESERVE ? d.getDateDepense() : r.dateDepense();
        if (date.isAfter(LocalDate.now(FUSEAU))) {
            throw new BusinessException("La date de la depense ne peut pas etre dans le futur");
        }
        if (!d.getCategorie().getId().equals(r.categorieId())) {
            d.setCategorie(categoriesDepense.categorieActive(r.categorieId()));
        }
        d.setLibelle(r.libelle().trim());
        d.setBeneficiaire(vide(r.beneficiaire()));
        d.setFournisseur(fournisseur(r.fournisseurId()));
        d.setDateDepense(date);
        d.setReference(vide(r.reference()));
        d.setNote(vide(r.note()));
        repository.flush();
        return Reponse.de(d);
    }

    static String motifSortie(DepensePdv d) {
        return tronquer("Depense " + d.getNumero() + " - " + d.getCategorie().getNom() + " : " + d.getLibelle());
    }

    /** Annulation : la depense ne compte plus ; payee depuis la caisse, sa sortie est retiree de la session. */
    public Reponse annuler(Long id, String motif, UtilisateurPrincipal auteur) {
        DepensePdv d = chargerValide(id);
        if (d.getStatut() == DepensePdv.Statut.VALIDE) {
            exigerAdminSiFonds(d, auteur, "annuler");
        }
        MouvementCaisse sortie = d.getMouvementCaisse();
        if (sortie != null) {
            d.setMouvementCaisse(null);
            repository.flush();
            caisseService.retirerSortie(sortie, "une depense");
        }
        d.setStatut(DepensePdv.Statut.ANNULEE);
        d.setAnnuleeLe(Instant.now());
        d.setAnnuleePar(auteur.getNomComplet());
        d.setMotifAnnulation(motif.trim());
        repository.flush();
        return Reponse.de(d);
    }

    private Fournisseur fournisseur(Long id) {
        return id == null ? null : fournisseurRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Fournisseur", id));
    }

    DepensePdv charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Depense", id));
    }

    /**
     * Une depense payee par le fonds de reserve ne se modifie et, une fois sortie,
     * ne s'annule que par l'administrateur : le gerant ne peut pas defaire ce que
     * l'administrateur a approuve.
     */
    static void exigerAdminSiFonds(DepensePdv d, UtilisateurPrincipal u, String action) {
        if (d.getMode() == ModeSortie.RESERVE && (u == null || !CircuitDepensesCaisse.administrateur(u))) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Seul l'administrateur peut " + action + (action.endsWith("'") ? "" : " ")
                            + "une depense payee par le fonds de reserve");
        }
    }

    private DepensePdv chargerValide(Long id) {
        DepensePdv d = charger(id);
        if (d.getStatut() == DepensePdv.Statut.ANNULEE) {
            throw new BusinessException("La depense " + d.getNumero() + " est annulee");
        }
        if (d.getStatut() == DepensePdv.Statut.REFUSEE) {
            throw new BusinessException("La depense " + d.getNumero() + " a ete refusee");
        }
        return d;
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String tronquer(String v) {
        return v.length() <= 255 ? v : v.substring(0, 255);
    }

    private static String motif(String q) {
        return q == null || q.isBlank() ? null : tg.parcauto.api.common.SpecificationUtils.motif(q);
    }
}
