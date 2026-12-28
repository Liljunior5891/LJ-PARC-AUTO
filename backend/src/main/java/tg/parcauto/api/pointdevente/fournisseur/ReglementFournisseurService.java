package tg.parcauto.api.pointdevente.fournisseur;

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
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.pointdevente.depense.ModeSortie;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reglement des dettes fournisseurs, les plus anciennes echeances d'abord.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReglementFournisseurService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final FournisseurRepository repository;
    private final ReglementFournisseurRepository reglementRepository;
    private final CommandeFournisseurRepository commandeRepository;
    private final CaisseService caisseService;
    private final NumerotationService numerotation;
    private final tg.parcauto.api.pointdevente.tresorerie.CoffreService soldesCoffre;
    private final AvanceFournisseurService avancesFournisseur;
    private final DetteFournisseurService dettesFournisseur;
    private final FournisseurService fournisseurs;

    public record ReglementLigne(Long id, String numero, LocalDate dateReglement, Long commandeId,
                                 String commandeNumero, BigDecimal montant, ModeSortie mode, String modeLibelle,
                                 String reference, String sessionNumero, String auteurNom, String note,
                                 ReglementFournisseur.Statut statut, String motifAnnulation) {

        static ReglementLigne de(ReglementFournisseur r) {
            return new ReglementLigne(r.getId(), r.getNumero(), r.getDateReglement(), r.getCommande().getId(),
                    r.getCommande().getNumero(), r.getMontant(), r.getMode(), r.getMode().getLibelle(),
                    r.getReference(), r.getSession() == null ? null : r.getSession().getNumero(), r.getAuteurNom(),
                    r.getNote(), r.getStatut(), r.getMotifAnnulation());
        }
    }

    public record ReglementRequete(
            @NotNull @Positive BigDecimal montant,
            @NotNull ModeSortie mode,
            /** Session de caisse ouverte, obligatoire pour le mode CAISSE. */
            Long sessionId,
            /** Commande a regler ; sans elle, les plus anciennes echeances passent d'abord. */
            Long commandeId,
            LocalDate dateReglement,
            @Size(max = 80) String reference,
            @Size(max = 255) String note) {
    }

    public record Imputation(String commandeNumero, BigDecimal montant) {
    }

    public record Recu(String numero, LocalDate dateReglement, Long fournisseurId, String fournisseurNom,
                       BigDecimal montant, ModeSortie mode, String modeLibelle, String reference,
                       String sessionNumero, List<Imputation> imputations, BigDecimal resteDu,
                       ReglementFournisseur.Statut statut) {
    }

    public record MotifAnnulation(@NotBlank @Size(max = 255) String motif) {
    }

    /**
     * Paiement d'un fournisseur : impute sur la commande choisie, ou sur les
     * echeances les plus anciennes. Paye depuis la caisse, il cree une sortie
     * d'especes dans la session ouverte.
     */
    public Recu regler(Long fournisseurId, ReglementRequete demande, UtilisateurPrincipal auteur) {
        Fournisseur f = fournisseurs.charger(fournisseurId);
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(fournisseurId);
        Map<Long, BigDecimal> regles = dettesFournisseur.regles(recues);
        List<CommandeFournisseur> cibles = new ArrayList<>();
        Map<Long, BigDecimal> restes = new HashMap<>();
        BigDecimal duAvant = BigDecimal.ZERO;
        for (CommandeFournisseur c : recues) {
            BigDecimal reste = DetteFournisseurService.dette(c, regles, aujourdhui).reste();
            duAvant = duAvant.add(reste);
            if (reste.signum() > 0 && (demande.commandeId() == null || c.getId().equals(demande.commandeId()))) {
                cibles.add(c);
                restes.put(c.getId(), reste);
            }
        }
        if (cibles.isEmpty()) {
            throw new BusinessException(demande.commandeId() == null
                    ? "Rien a regler : " + f.getNom() + " est entierement paye"
                    : "Cette commande n'a plus rien a regler");
        }
        BigDecimal du = restes.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal montant = montant(demande.montant());
        if (montant.compareTo(du) > 0) {
            throw new BusinessException("Le montant depasse ce qui reste du (" + entier(du) + " F)");
        }
        LocalDate date = demande.dateReglement() == null ? aujourdhui : demande.dateReglement();
        if (date.isAfter(aujourdhui)) {
            throw new BusinessException("La date du reglement ne peut pas etre dans le futur");
        }
        // Le fonds de reserve paie des depenses, pas les fournisseurs.
        boolean parAvance = demande.mode() == ModeSortie.AVANCE;
        if (!parAvance && (!demande.mode().propose() || demande.mode() == ModeSortie.RESERVE)) {
            throw new BusinessException("Choisissez la caisse, le coffre, la banque ou l'avance deja versee");
        }
        if (parAvance) {
            repository.verrouiller(fournisseurId);
            BigDecimal avance = avancesFournisseur.soldeAvance(fournisseurId);
            if (montant.compareTo(avance) > 0) {
                throw new BusinessException("L'avance disponible chez " + f.getNom() + " n'est que de " + entier(avance) + " F");
            }
        }
        Long coffre = demande.mode() == ModeSortie.COFFRE ? soldesCoffre.exigerCoffre(auteur, montant) : null;
        String numero = numerotation.prochainNumero("RF");
        MouvementCaisse sortie = null;
        if (demande.mode() == ModeSortie.CAISSE) {
            avancesFournisseur.exigerCaisseLibre(auteur);
            if (demande.sessionId() == null) {
                throw new BusinessException("Choisissez la caisse ouverte d'ou sortent les especes");
            }
            sortie = caisseService.sortie(demande.sessionId(), montant,
                    tronquer("Reglement fournisseur " + f.getNom() + " - " + numero), auteur);
        }
        List<Imputation> imputations = new ArrayList<>();
        BigDecimal resteAImputer = montant;
        for (CommandeFournisseur c : cibles) {
            if (resteAImputer.signum() <= 0) {
                break;
            }
            BigDecimal part = resteAImputer.min(restes.get(c.getId()));
            ReglementFournisseur r = new ReglementFournisseur();
            r.setNumero(numero);
            r.setFournisseur(f);
            r.setCommande(c);
            r.setMontant(part);
            r.setMode(demande.mode());
            r.setReference(vide(demande.reference()));
            r.setDateReglement(date);
            r.setSession(sortie == null ? null : sortie.getSession());
            r.setMouvementCaisse(sortie);
            r.setCoffreId(coffre);
            r.setAuteurNom(auteur.getNomComplet());
            r.setNote(vide(demande.note()));
            reglementRepository.save(r);
            imputations.add(new Imputation(c.getNumero(), part));
            resteAImputer = resteAImputer.subtract(part);
        }
        return new Recu(numero, date, f.getId(), f.getNom(), montant, demande.mode(), demande.mode().getLibelle(),
                vide(demande.reference()), sortie == null ? null : sortie.getSession().getNumero(), imputations,
                duAvant.subtract(montant), ReglementFournisseur.Statut.VALIDE);
    }

    /** Annule un paiement : la dette revient ; paye depuis la caisse, sa sortie est retiree de la session. */
    public Recu annuler(String numero, String motif, UtilisateurPrincipal auteur) {
        List<ReglementFournisseur> lignes = reglementRepository.parNumero(numero);
        if (lignes.isEmpty()) {
            throw new ResourceNotFoundException("Reglement introuvable : " + numero);
        }
        ReglementFournisseur premiere = lignes.get(0);
        if (premiere.getStatut() == ReglementFournisseur.Statut.ANNULE) {
            throw new BusinessException("Le reglement " + numero + " est deja annule");
        }
        MouvementCaisse sortie = premiere.getMouvementCaisse();
        if (sortie != null) {
            lignes.forEach(l -> l.setMouvementCaisse(null));
            reglementRepository.flush();
            caisseService.retirerSortie(sortie, "un reglement");
        }
        Instant maintenant = Instant.now();
        BigDecimal total = BigDecimal.ZERO;
        List<Imputation> imputations = new ArrayList<>();
        for (ReglementFournisseur l : lignes) {
            l.setStatut(ReglementFournisseur.Statut.ANNULE);
            l.setAnnuleLe(maintenant);
            l.setAnnulePar(auteur.getNomComplet());
            l.setMotifAnnulation(motif.trim());
            total = total.add(l.getMontant());
            imputations.add(new Imputation(l.getCommande().getNumero(), l.getMontant()));
        }
        reglementRepository.flush();
        Fournisseur f = premiere.getFournisseur();
        return new Recu(numero, premiere.getDateReglement(), f.getId(), f.getNom(), total, premiere.getMode(),
                premiere.getMode().getLibelle(), premiere.getReference(),
                premiere.getSession() == null ? null : premiere.getSession().getNumero(), imputations,
                dettesFournisseur.totalDu(f.getId()), ReglementFournisseur.Statut.ANNULE);
    }

    /**
     * Apres une reception : la dette de la commande est reglee d'office avec
     * l'avance disponible chez le fournisseur. Renvoie le montant impute.
     */
    public BigDecimal imputerAvance(CommandeFournisseur c, String auteurNom) {
        if (c.getFiche() == null || !c.isDetteSuivie()) {
            return BigDecimal.ZERO;
        }
        Fournisseur f = repository.verrouiller(c.getFiche().getId()).orElse(c.getFiche());
        BigDecimal avance = avancesFournisseur.soldeAvance(f.getId());
        if (avance.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        reglementRepository.flush();
        BigDecimal reste = DetteFournisseurService.dette(c, dettesFournisseur.regles(List.of(c)), LocalDate.now(FUSEAU)).reste();
        BigDecimal part = avance.min(reste);
        if (part.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        ReglementFournisseur r = new ReglementFournisseur();
        r.setNumero(numerotation.prochainNumero("RF"));
        r.setFournisseur(f);
        r.setCommande(c);
        r.setMontant(part);
        r.setMode(ModeSortie.AVANCE);
        r.setDateReglement(LocalDate.now(FUSEAU));
        r.setAuteurNom(auteurNom);
        r.setNote("Reglee d'office avec l'avance versee");
        reglementRepository.save(r);
        return part;
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String tronquer(String v) {
        return v.length() <= 255 ? v : v.substring(0, 255);
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue());
    }

    private static BigDecimal montant(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
