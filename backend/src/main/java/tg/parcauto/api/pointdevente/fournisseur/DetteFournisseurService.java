package tg.parcauto.api.pointdevente.fournisseur;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Dettes envers les fournisseurs : une par commande recue, avec son echeance et ce qui reste du.
 * <p>
 * Une commande recue doit sa valeur recue ; son reste est cette valeur moins
 * ses reglements valides. Rien n'est stocke en double : le solde ne derive pas.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DetteFournisseurService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final ReglementFournisseurRepository reglementRepository;
    private final CommandeFournisseurRepository commandeRepository;

    /** Commande recue et ce qu'il reste a payer dessus. */
    public record Dette(Long commandeId, String numero, LocalDate dateCommande, Instant recueLe,
                        BigDecimal montantRecu, BigDecimal regle, BigDecimal reste, LocalDate echeance,
                        boolean enRetard) {
    }

    /** Situation de paiement d'une commande, pour sa fiche. */
    public record Situation(boolean detteSuivie, BigDecimal montantRecu, BigDecimal regle, BigDecimal reste,
                            LocalDate echeance, boolean enRetard, Long fournisseurId,
                            List<ReglementFournisseurService.ReglementLigne> reglements) {
    }

    /** Totaux pour le tableau de bord. */
    public record Totaux(BigDecimal du, BigDecimal enRetard, long fournisseursEnRetard) {
    }

    /**
     * A chaque reception, la valeur recue s'ajoute a la dette, payable avant
     * l'echeance du fournisseur (comptee depuis la derniere reception).
     */
    public void ouvrirDette(CommandeFournisseur commande, BigDecimal valeurRecue) {
        BigDecimal avant = commande.getMontantRecu() == null ? BigDecimal.ZERO : commande.getMontantRecu();
        // Une livraison precedente reste impayee : son echeance tient pour la dette (les
        // reglements soldent la plus ancienne d'abord), une nouvelle reception ne la repousse pas.
        boolean impayeAnterieur = avant.signum() > 0 && commande.getEcheance() != null && commande.getId() != null
                && regles(List.of(commande)).getOrDefault(commande.getId(), BigDecimal.ZERO).compareTo(avant) < 0;
        commande.setMontantRecu(montant(avant.add(valeurRecue)));
        commande.setDetteSuivie(true);
        if (impayeAnterieur) {
            return;
        }
        Integer delai = commande.getFiche() == null ? null : commande.getFiche().getDelaiPaiementJours();
        commande.setEcheance(LocalDate.now(FUSEAU).plusDays(delai == null ? 0 : delai));
    }

    @Transactional(readOnly = true)
    public Situation situation(CommandeFournisseur c) {
        List<ReglementFournisseurService.ReglementLigne> reglements = reglementRepository.deLaCommande(c.getId()).stream()
                .map(ReglementFournisseurService.ReglementLigne::de).toList();
        if (!c.getStatut().recue()) {
            return new Situation(c.isDetteSuivie(), null, BigDecimal.ZERO, BigDecimal.ZERO, null, false,
                    c.getFiche() == null ? null : c.getFiche().getId(), reglements);
        }
        Dette d = dette(c, regles(List.of(c)), LocalDate.now(FUSEAU));
        return new Situation(c.isDetteSuivie(), d.montantRecu(), d.regle(), c.isDetteSuivie() ? d.reste() : BigDecimal.ZERO,
                c.getEcheance(), c.isDetteSuivie() && d.enRetard(), c.getFiche() == null ? null : c.getFiche().getId(),
                reglements);
    }

    @Transactional(readOnly = true)
    public Totaux totaux() {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(null);
        Map<Long, BigDecimal> regles = regles(recues);
        BigDecimal du = BigDecimal.ZERO;
        BigDecimal retard = BigDecimal.ZERO;
        java.util.Set<Long> enRetard = new java.util.HashSet<>();
        for (CommandeFournisseur c : recues) {
            Dette d = dette(c, regles, aujourdhui);
            du = du.add(d.reste());
            if (d.enRetard()) {
                retard = retard.add(d.reste());
                enRetard.add(c.getFiche() == null ? -c.getId() : c.getFiche().getId());
            }
        }
        return new Totaux(du, retard, enRetard.size());
    }

    /** Dettes de chaque commande recue, pour les rapports. */
    @Transactional(readOnly = true)
    public List<Dette> toutesLesDettes() {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(null);
        Map<Long, BigDecimal> regles = regles(recues);
        return recues.stream().map(c -> dette(c, regles, aujourdhui)).filter(d -> d.reste().signum() > 0).toList();
    }

    BigDecimal totalDu(Long fournisseurId) {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(fournisseurId);
        Map<Long, BigDecimal> regles = regles(recues);
        return recues.stream().map(c -> dette(c, regles, aujourdhui).reste()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Situation de paiement des commandes receptionnees parmi celles donnees, par id de commande. */
    @Transactional(readOnly = true)
    public Map<Long, Dette> dettesDe(List<CommandeFournisseur> commandes) {
        List<CommandeFournisseur> recues = commandes.stream()
                .filter(c -> c.getStatut().recue()).toList();
        Map<Long, BigDecimal> regles = regles(recues);
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        Map<Long, Dette> dettes = new HashMap<>();
        for (CommandeFournisseur c : recues) {
            dettes.put(c.getId(), dette(c, regles, aujourdhui));
        }
        return dettes;
    }

    Map<Long, BigDecimal> regles(List<CommandeFournisseur> commandes) {
        if (commandes.isEmpty()) {
            return Map.of();
        }
        return reglementRepository.reglesParCommande(commandes.stream().map(CommandeFournisseur::getId).toList())
                .stream().collect(Collectors.toMap(l -> (Long) l[0], l -> (BigDecimal) l[1]));
    }

    static Dette dette(CommandeFournisseur c, Map<Long, BigDecimal> regles, LocalDate aujourdhui) {
        BigDecimal recu = c.getMontantRecu() == null ? BigDecimal.ZERO : c.getMontantRecu();
        BigDecimal regle = regles.getOrDefault(c.getId(), BigDecimal.ZERO);
        BigDecimal reste = recu.subtract(regle).max(BigDecimal.ZERO);
        boolean retard = reste.signum() > 0 && c.getEcheance() != null && c.getEcheance().isBefore(aujourdhui);
        return new Dette(c.getId(), c.getNumero(), c.getDateCommande(), c.getRecueLe(), recu, regle, reste,
                c.getEcheance(), retard);
    }

    /** [du, en retard] par fiche. */
    Map<Long, BigDecimal[]> dettesParFiche() {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(null);
        Map<Long, BigDecimal> regles = regles(recues);
        Map<Long, BigDecimal[]> parFiche = new HashMap<>();
        for (CommandeFournisseur c : recues) {
            if (c.getFiche() == null) {
                continue;
            }
            Dette d = dette(c, regles, aujourdhui);
            BigDecimal[] cumul = parFiche.computeIfAbsent(c.getFiche().getId(),
                    k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            cumul[0] = cumul[0].add(d.reste());
            if (d.enRetard()) {
                cumul[1] = cumul[1].add(d.reste());
            }
        }
        return parFiche;
    }

    Map<Long, LocalDate> prochainesEcheances() {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<CommandeFournisseur> recues = commandeRepository.dettes(null);
        Map<Long, BigDecimal> regles = regles(recues);
        Map<Long, LocalDate> echeances = new HashMap<>();
        for (CommandeFournisseur c : recues) {
            if (c.getFiche() != null && c.getEcheance() != null && dette(c, regles, aujourdhui).reste().signum() > 0) {
                echeances.merge(c.getFiche().getId(), c.getEcheance(), (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        return echeances;
    }

    private static BigDecimal montant(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
