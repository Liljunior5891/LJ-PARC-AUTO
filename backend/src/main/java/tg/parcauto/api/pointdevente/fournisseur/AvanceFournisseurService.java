package tg.parcauto.api.pointdevente.fournisseur;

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
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Avances versees aux fournisseurs avant la livraison, et leur remboursement.
 * <p>
 * Avances : l'entreprise verse de l'argent a un fournisseur sans marchandise.
 * A chaque reception, la dette est reglee d'office avec l'avance disponible
 * (reglement de mode AVANCE, sans mouvement d'argent). Le fournisseur peut
 * rembourser une avance, sur le compte de l'entreprise.
 * Solde d'avance = avances valides - remboursements - dettes reglees avec l'avance.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AvanceFournisseurService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final FournisseurRepository repository;
    private final ReglementFournisseurRepository reglementRepository;
    private final CommandeFournisseurRepository commandeRepository;
    private final CaisseService caisseService;
    private final NumerotationService numerotation;
    private final tg.parcauto.api.pointdevente.tresorerie.CoffreService soldesCoffre;
    private final tg.parcauto.api.pointdevente.reglage.ReglagePdvService reglagesPdv;
    private final AvanceFournisseurRepository avanceRepository;

    /** Avance versee au fournisseur, ou remboursement d'avance. */
    public record AvanceLigne(Long id, String numero, AvanceFournisseur.Type type, LocalDate date, BigDecimal montant,
                              ModeSortie mode, String modeLibelle, String commandeNumero, String reference,
                              String sessionNumero, String note, String auteurNom, AvanceFournisseur.Statut statut,
                              String motifAnnulation) {

        static AvanceLigne de(AvanceFournisseur a) {
            return new AvanceLigne(a.getId(), a.getNumero(), a.getType(), a.getDateOperation(), a.getMontant(), a.getMode(),
                    a.getMode().getLibelle(), a.getCommande() == null ? null : a.getCommande().getNumero(),
                    a.getReference(), a.getSession() == null ? null : a.getSession().getNumero(), a.getNote(),
                    a.getAuteurNom(), a.getStatut(), a.getMotifAnnulation());
        }
    }

    public record AvanceRequete(
            @NotNull @Positive BigDecimal montant,
            /** Avance : CAISSE, COFFRE ou BANQUE ; remboursement : BANQUE. */
            @NotNull ModeSortie mode,
            Long sessionId,
            /** Commande pour laquelle l'avance est versee (facultatif). */
            Long commandeId,
            LocalDate date,
            @Size(max = 80) String reference,
            @Size(max = 255) String note) {
    }

    /** Avance versee au fournisseur et pas encore utilisee. */
    @Transactional(readOnly = true)
    public BigDecimal soldeAvance(Long fournisseurId) {
        return avancesParFiche(fournisseurId).getOrDefault(fournisseurId, BigDecimal.ZERO);
    }

    /**
     * L'entreprise verse une avance au fournisseur, depuis la caisse (sortie
     * d'especes de la session ouverte), le coffre du gerant ou la banque.
     */
    public AvanceLigne verserAvance(Long fournisseurId, AvanceRequete demande, UtilisateurPrincipal auteur) {
        Fournisseur f = repository.verrouiller(fournisseurId).orElseThrow(() -> ResourceNotFoundException.of("Fournisseur", fournisseurId));
        if (!f.isActif()) {
            throw new BusinessException("Le fournisseur " + f.getNom() + " est archive");
        }
        if (demande.mode() != ModeSortie.CAISSE && demande.mode() != ModeSortie.COFFRE && demande.mode() != ModeSortie.BANQUE) {
            throw new BusinessException("Choisissez la caisse, le coffre ou la banque");
        }
        BigDecimal montant = montant(demande.montant());
        LocalDate date = dateOperation(demande.date());
        CommandeFournisseur commande = null;
        if (demande.commandeId() != null) {
            commande = commandeRepository.findById(demande.commandeId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Commande fournisseur", demande.commandeId()));
            if (commande.getFiche() == null || !commande.getFiche().getId().equals(fournisseurId)) {
                throw new BusinessException("La commande " + commande.getNumero() + " n'est pas passee chez " + f.getNom());
            }
            if (commande.getStatut() == CommandeFournisseur.Statut.ANNULEE || commande.getStatut() == CommandeFournisseur.Statut.RECUE) {
                throw new BusinessException("La commande " + commande.getNumero() + " est close : versez une avance libre");
            }
        }
        String numero = numerotation.prochainNumero("AVF");
        AvanceFournisseur a = new AvanceFournisseur();
        a.setNumero(numero);
        a.setFournisseur(f);
        a.setCommande(commande);
        a.setType(AvanceFournisseur.Type.AVANCE);
        a.setMontant(montant);
        a.setMode(demande.mode());
        if (demande.mode() == ModeSortie.COFFRE) {
            a.setCoffreId(soldesCoffre.exigerCoffre(auteur, montant));
        }
        if (demande.mode() == ModeSortie.CAISSE) {
            exigerCaisseLibre(auteur);
            if (demande.sessionId() == null) {
                throw new BusinessException("Choisissez la caisse ouverte d'ou sortent les especes");
            }
            MouvementCaisse sortie = caisseService.sortie(demande.sessionId(), montant,
                    tronquer("Avance fournisseur " + f.getNom() + " - " + numero), auteur);
            a.setMouvementCaisse(sortie);
            a.setSession(sortie.getSession());
        }
        a.setReference(vide(demande.reference()));
        a.setDateOperation(date);
        a.setNote(vide(demande.note()));
        a.setAuteurNom(auteur.getNomComplet());
        return AvanceLigne.de(avanceRepository.save(a));
    }

    /** Le fournisseur rend tout ou partie de l'avance, sur le compte de l'entreprise. */
    public AvanceLigne rembourserAvance(Long fournisseurId, AvanceRequete demande, UtilisateurPrincipal auteur) {
        Fournisseur f = repository.verrouiller(fournisseurId).orElseThrow(() -> ResourceNotFoundException.of("Fournisseur", fournisseurId));
        BigDecimal montant = montant(demande.montant());
        BigDecimal avance = soldeAvance(fournisseurId);
        if (montant.compareTo(avance) > 0) {
            throw new BusinessException("L'avance disponible chez " + f.getNom() + " n'est que de " + entier(avance) + " F");
        }
        AvanceFournisseur a = new AvanceFournisseur();
        a.setNumero(numerotation.prochainNumero("RAF"));
        a.setFournisseur(f);
        a.setType(AvanceFournisseur.Type.REMBOURSEMENT);
        a.setMontant(montant);
        a.setMode(ModeSortie.BANQUE);
        a.setReference(vide(demande.reference()));
        a.setDateOperation(dateOperation(demande.date()));
        a.setNote(vide(demande.note()));
        a.setAuteurNom(auteur.getNomComplet());
        return AvanceLigne.de(avanceRepository.save(a));
    }

    /**
     * Annule une avance (ou un remboursement) saisie par erreur. Une avance deja
     * utilisee pour regler une dette ne s'annule pas : annulez d'abord ce reglement.
     */
    public AvanceLigne annulerAvance(String numero, String motif, UtilisateurPrincipal auteur) {
        AvanceFournisseur a = avanceRepository.findByNumero(numero)
                .orElseThrow(() -> new ResourceNotFoundException("Avance introuvable : " + numero));
        if (a.getStatut() == AvanceFournisseur.Statut.ANNULE) {
            throw new BusinessException("L'operation " + numero + " est deja annulee");
        }
        repository.verrouiller(a.getFournisseur().getId());
        if (a.getType() == AvanceFournisseur.Type.AVANCE && a.getMontant().compareTo(soldeAvance(a.getFournisseur().getId())) > 0) {
            throw new BusinessException("Cette avance a deja servi a regler des dettes : annulez d'abord ces reglements");
        }
        MouvementCaisse sortie = a.getMouvementCaisse();
        if (sortie != null) {
            a.setMouvementCaisse(null);
            avanceRepository.flush();
            caisseService.retirerSortie(sortie, "une avance");
        }
        a.setStatut(AvanceFournisseur.Statut.ANNULE);
        a.setAnnuleLe(Instant.now());
        a.setAnnulePar(auteur.getNomComplet());
        a.setMotifAnnulation(motif.trim());
        return AvanceLigne.de(a);
    }

    /** Solde d'avance par fiche (toutes, ou une seule). */
    Map<Long, BigDecimal> avancesParFiche(Long fournisseurId) {
        Map<Long, BigDecimal> soldes = new HashMap<>();
        for (Object[] l : avanceRepository.netParFiche(fournisseurId)) {
            soldes.merge((Long) l[0], (BigDecimal) l[1], BigDecimal::add);
        }
        for (Object[] l : reglementRepository.avanceUtilisee(fournisseurId)) {
            soldes.merge((Long) l[0], ((BigDecimal) l[1]).negate(), BigDecimal::add);
        }
        return soldes;
    }

    /** Avec la validation des depenses de caisse, seul l'administrateur sort des especes sans visa. */
    /**
     * Avec la validation des depenses de caisse, aucune sortie d'especes du tiroir sans visa :
     * le fournisseur est paye depuis le coffre ou la banque (l'administrateur reste libre).
     */
    void exigerCaisseLibre(UtilisateurPrincipal auteur) {
        if (reglagesPdv.validationDepensesCaisse()
                && auteur.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            throw new BusinessException("La validation des depenses de caisse est activee : payez le fournisseur"
                    + " depuis le coffre ou la banque, ou par une depense de caisse soumise a validation");
        }
    }

    private static LocalDate dateOperation(LocalDate demandee) {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        LocalDate date = demandee == null ? aujourdhui : demandee;
        if (date.isAfter(aujourdhui)) {
            throw new BusinessException("La date ne peut pas etre dans le futur");
        }
        return date;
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
