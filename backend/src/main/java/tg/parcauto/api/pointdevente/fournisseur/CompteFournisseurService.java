package tg.parcauto.api.pointdevente.fournisseur;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Compte d'un fournisseur : commandes, dettes, reglements et avances, a l'ecran et en PDF.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteFournisseurService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final ReglementFournisseurRepository reglementRepository;
    private final CommandeFournisseurRepository commandeRepository;
    private final AvanceFournisseurRepository avanceRepository;
    private final DetteFournisseurService dettesFournisseur;
    private final FournisseurService fournisseurs;

    public record CommandeLigne(Long id, String numero, LocalDate dateCommande, CommandeFournisseur.Statut statut,
                                BigDecimal total, BigDecimal montantRecu, Instant recueLe) {
    }

    public record Compte(FournisseurService.Reponse fournisseur, List<DetteFournisseurService.Dette> dettes, List<ReglementFournisseurService.ReglementLigne> reglements,
                         List<CommandeLigne> commandes, List<AvanceFournisseurService.AvanceLigne> avances) {
    }

    @Transactional(readOnly = true)
    public Compte compte(Long id) {
        Fournisseur f = fournisseurs.charger(id);
        List<CommandeFournisseur> recues = commandeRepository.dettes(id);
        Map<Long, BigDecimal> regles = dettesFournisseur.regles(recues);
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        List<DetteFournisseurService.Dette> dettes = recues.stream()
                .map(c -> DetteFournisseurService.dette(c, regles, aujourdhui))
                .filter(d -> d.reste().signum() > 0)
                .toList();
        List<CommandeLigne> commandes = commandeRepository.deLaFiche(id, PageRequest.of(0, 50)).stream()
                .map(c -> new CommandeLigne(c.getId(), c.getNumero(), c.getDateCommande(), c.getStatut(),
                        montant(c.total()), c.getMontantRecu(), c.getRecueLe()))
                .toList();
        return new Compte(fournisseurs.reponse(f),
                dettes,
                reglementRepository.duFournisseur(id).stream().map(ReglementFournisseurService.ReglementLigne::de).toList(),
                commandes,
                avanceRepository.findByFournisseurIdOrderByDateOperationDescIdDesc(id).stream().map(AvanceFournisseurService.AvanceLigne::de).toList());
    }

    private static BigDecimal montant(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
