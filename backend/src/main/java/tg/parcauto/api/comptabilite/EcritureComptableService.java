package tg.parcauto.api.comptabilite;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ecritures comptables : journal, saisie a la main et contre-passation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EcritureComptableService {

    static final Set<String> JOURNAUX = Set.of("VE", "AC", "CA", "BQ", "PA", "OD");

    private final MoteurComptable moteur;
    private final CompteComptableRepository comptes;
    private final EcritureComptableRepository ecritures;
    private final LigneEcritureRepository lignes;
    private final ClotureComptaService cloturesCompta;
    private final PlanComptableService planComptable;

    public record LigneReponse(Long id, String compte, String libelleCompte, String libelle, BigDecimal debit, BigDecimal credit,
                               LocalDate rapprocheLe) {
    }

    public record EcritureReponse(Long id, String numero, String journal, LocalDate date, String libelle, String piece,
                                  String sourceType, boolean automatique, String auteur, BigDecimal total, List<LigneReponse> lignes) {
    }

    public record LigneRequete(@NotBlank String compte, @Size(max = 200) String libelle,
                               @NotNull @PositiveOrZero BigDecimal debit, @NotNull @PositiveOrZero BigDecimal credit) {
    }

    public record EcritureRequete(@NotBlank String journal, @NotNull LocalDate date, @NotBlank @Size(max = 200) String libelle,
                                  @Size(max = 60) String piece, @NotEmpty @Size(min = 2, max = 200) List<@Valid LigneRequete> lignes) {
    }

    @Transactional(readOnly = true)
    public List<EcritureReponse> ecritures(LocalDate du, LocalDate au, String journal, String q) {
        Map<String, String> libelles = planComptable.libelles();
        String filtre = q == null ? null : q.trim().toLowerCase();
        return ecritures.periode(du, au).stream()
                .filter(e -> journal == null || journal.isBlank() || e.getJournal().equals(journal))
                .filter(e -> filtre == null || filtre.isEmpty() || e.getLibelle().toLowerCase().contains(filtre)
                        || e.getNumero().toLowerCase().contains(filtre) || (e.getPiece() != null && e.getPiece().toLowerCase().contains(filtre)))
                .map(e -> reponse(e, libelles)).toList();
    }

    EcritureReponse reponse(EcritureComptable e, Map<String, String> libelles) {
        BigDecimal total = BigDecimal.ZERO;
        List<LigneReponse> l = new ArrayList<>();
        for (LigneEcriture x : e.getLignes()) {
            total = total.add(x.getDebit());
            l.add(new LigneReponse(x.getId(), x.getCompte(), libelles.get(x.getCompte()), x.getLibelle(), x.getDebit(), x.getCredit(),
                    x.getRapprocheLe()));
        }
        return new EcritureReponse(e.getId(), e.getNumero(), e.getJournal(), e.getDateEcriture(), e.getLibelle(), e.getPiece(),
                e.getSourceType(), e.getSourceType() != null, e.getAuteur(), total, l);
    }

    public EcritureReponse saisir(EcritureRequete r, String auteur) {
        moteur.reglage();
        if (!JOURNAUX.contains(r.journal())) {
            throw new BusinessException("Journal inconnu");
        }
        cloturesCompta.exigerOuvert(r.date());
        Map<String, CompteComptable> plan = comptes.findAll().stream().collect(Collectors.toMap(CompteComptable::getNumero, c -> c));
        EcritureComptable e = new EcritureComptable();
        e.setJournal(r.journal());
        e.setDateEcriture(r.date());
        e.setLibelle(r.libelle().trim());
        e.setPiece(r.piece() == null || r.piece().isBlank() ? null : r.piece().trim());
        e.setAuteur(MoteurComptable.couper(auteur, 150));
        for (LigneRequete l : r.lignes()) {
            CompteComptable c = plan.get(l.compte());
            if (c == null || !c.isActif()) {
                throw new BusinessException("Le compte " + l.compte() + " n'est pas au plan ou n'est plus actif");
            }
            if ((l.debit().signum() > 0) == (l.credit().signum() > 0)) {
                throw new BusinessException("Chaque ligne porte un montant au debit ou au credit, pas les deux");
            }
            if (l.debit().scale() > 2 || l.credit().scale() > 2) {
                throw new BusinessException("Montants a deux decimales au plus");
            }
            MoteurComptable.ajouterLigne(e, l.compte(), l.libelle() == null || l.libelle().isBlank() ? null : l.libelle().trim(),
                    l.debit().signum() > 0 ? l.debit() : l.credit().negate());
        }
        BigDecimal solde = e.getLignes().stream().map(x -> x.getDebit().subtract(x.getCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (solde.signum() != 0) {
            throw new BusinessException("L'ecriture n'est pas equilibree : ecart de " + solde.abs() + " F entre debit et credit");
        }
        return reponse(moteur.enregistrer(e), planComptable.libelles());
    }

    /** Contre-passe une ecriture saisie a la main ; une ecriture automatique se corrige dans son module. */
    public EcritureReponse extourner(Long id, LocalDate date, String auteur) {
        EcritureComptable source = ecritures.findById(id).orElseThrow(() -> new ResourceNotFoundException("Ecriture introuvable"));
        if (source.getSourceType() != null) {
            throw new BusinessException("Cette ecriture vient d'un module : annulez ou corrigez l'operation dans son module, "
                    + "la comptabilite suivra");
        }
        LocalDate jour = date == null ? LocalDate.now(SourcesComptables.FUSEAU) : date;
        cloturesCompta.exigerOuvert(jour);
        EcritureComptable e = new EcritureComptable();
        e.setJournal(source.getJournal());
        e.setDateEcriture(jour);
        e.setLibelle(MoteurComptable.couper("Extourne " + source.getNumero() + " - " + source.getLibelle(), 200));
        e.setPiece(source.getPiece());
        e.setAuteur(MoteurComptable.couper(auteur, 150));
        for (LigneEcriture l : source.getLignes()) {
            MoteurComptable.ajouterLigne(e, l.getCompte(), l.getLibelle(), l.getCredit().subtract(l.getDebit()));
        }
        return reponse(moteur.enregistrer(e), planComptable.libelles());
    }
}
