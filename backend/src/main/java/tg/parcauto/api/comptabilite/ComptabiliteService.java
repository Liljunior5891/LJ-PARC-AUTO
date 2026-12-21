package tg.parcauto.api.comptabilite;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.finance.depense.CategorieChargeRepository;
import tg.parcauto.api.finance.depense.CategorieDepense;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.depense.CategorieDepensePdvRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Plan comptable, saisie, etats, TVA, cloture des mois et rapprochement bancaire. */
@Service
@RequiredArgsConstructor
@Transactional
public class ComptabiliteService {

    static final Set<String> JOURNAUX = Set.of("VE", "AC", "CA", "BQ", "PA", "OD");

    private final MoteurComptable moteur;
    private final SourcesComptables sources;
    private final CompteComptableRepository comptes;
    private final AffectationCompteRepository affectations;
    private final ClotureComptaRepository clotures;
    private final EcritureComptableRepository ecritures;
    private final LigneEcritureRepository lignes;
    private final CategorieDepensePdvRepository categoriesPdv;
    private final CategorieChargeRepository categoriesCharge;
    private final ModuleService modules;

    // ------------------------------------------------------------- reglages

    public record Reglages(@NotNull LocalDate dateDebut, boolean assujettiTva,
                           @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tauxTva) {
    }

    public Reglages reglages() {
        ReglageCompta r = moteur.reglage();
        return new Reglages(r.getDateDebut(), r.isAssujettiTva(), r.getTauxTva());
    }

    public Reglages modifierReglages(Reglages requete) {
        ReglageCompta r = moteur.reglage();
        r.setDateDebut(requete.dateDebut());
        r.setAssujettiTva(requete.assujettiTva());
        r.setTauxTva(requete.tauxTva());
        return reglages();
    }

    // ------------------------------------------------------------- plan comptable

    public record CompteReponse(Long id, String numero, String libelle, boolean actif) {
    }

    public record CompteRequete(@NotBlank @Pattern(regexp = "[1-9][0-9]{1,11}", message = "Numero de 2 a 12 chiffres") String numero,
                                @NotBlank @Size(max = 150) String libelle, boolean actif) {
    }

    public List<CompteReponse> plan() {
        moteur.reglage();
        return comptes.findAllByOrderByNumeroAsc().stream()
                .map(c -> new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif())).toList();
    }

    public CompteReponse creerCompte(CompteRequete r) {
        moteur.reglage();
        if (comptes.existsByNumero(r.numero())) {
            throw new BusinessException("Le compte " + r.numero() + " existe deja");
        }
        CompteComptable c = new CompteComptable();
        c.setNumero(r.numero());
        c.setLibelle(r.libelle().trim());
        c.setActif(true);
        c = comptes.save(c);
        return new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif());
    }

    public CompteReponse modifierCompte(Long id, CompteRequete r) {
        CompteComptable c = comptes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
        c.setLibelle(r.libelle().trim());
        c.setActif(r.actif());
        return new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif());
    }

    /** Libelles des comptes (y compris ceux utilises sans etre au plan). */
    Map<String, String> libelles() {
        return comptes.findAll().stream().collect(Collectors.toMap(CompteComptable::getNumero, CompteComptable::getLibelle));
    }

    // ------------------------------------------------------------- comptes des categories

    public record Affectation(String cle, String module, String categorie, String compte) {
    }

    public record AffectationRequete(@NotBlank @Size(max = 40) String cle,
                                     @NotBlank @Pattern(regexp = "6[0-9]{1,11}", message = "Choisissez un compte de charge (classe 6)") String compte) {
    }

    public List<Affectation> affectations() {
        Long entreprise = ContexteEntreprise.exiger();
        Map<String, String> choisis = affectations.findAll().stream()
                .collect(Collectors.toMap(AffectationCompte::getCle, AffectationCompte::getCompte));
        List<Affectation> l = new ArrayList<>();
        if (modules.estActif(entreprise, ModuleApplicatif.POINT_DE_VENTE)) {
            categoriesPdv.findAllByOrderByOrdreAscNomAsc().forEach(c -> l.add(new Affectation("PDV:" + c.getId(), "Point de vente",
                    c.getNom(), choisis.getOrDefault("PDV:" + c.getId(), PlanSyscohada.CHARGES_DIVERSES))));
        }
        if (modules.estActif(entreprise, ModuleApplicatif.GESTION_PARC)) {
            for (CategorieDepense c : CategorieDepense.values()) {
                if (c == CategorieDepense.CHARGE_GENERALE) {
                    continue;
                }
                l.add(new Affectation("PARC:" + c.name(), "Parc automobile", c.getLibelle(), choisis.getOrDefault("PARC:" + c.name(),
                        PlanSyscohada.CHARGES_PARC.getOrDefault(c.name(), PlanSyscohada.CHARGES_DIVERSES))));
            }
            categoriesCharge.findAllByOrderByOrdreAscNomAsc().forEach(c -> l.add(new Affectation("CHARGE:" + c.getId(),
                    "Parc automobile", c.getNom(), choisis.getOrDefault("CHARGE:" + c.getId(), PlanSyscohada.CHARGES_DIVERSES))));
        }
        return l;
    }

    public void affecter(AffectationRequete r) {
        if (!r.cle().matches("(PDV|CHARGE):[0-9]+|PARC:[A-Z_]+")) {
            throw new BusinessException("Categorie inconnue");
        }
        AffectationCompte a = affectations.findByCle(r.cle()).orElseGet(AffectationCompte::new);
        a.setCle(r.cle());
        a.setCompte(r.compte());
        affectations.save(a);
    }

    // ------------------------------------------------------------- ecritures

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
        Map<String, String> libelles = libelles();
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
        exigerOuvert(r.date());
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
        return reponse(moteur.enregistrer(e), libelles());
    }

    /** Contre-passe une ecriture saisie a la main ; une ecriture automatique se corrige dans son module. */
    public EcritureReponse extourner(Long id, LocalDate date, String auteur) {
        EcritureComptable source = ecritures.findById(id).orElseThrow(() -> new ResourceNotFoundException("Ecriture introuvable"));
        if (source.getSourceType() != null) {
            throw new BusinessException("Cette ecriture vient d'un module : annulez ou corrigez l'operation dans son module, "
                    + "la comptabilite suivra");
        }
        LocalDate jour = date == null ? LocalDate.now(SourcesComptables.FUSEAU) : date;
        exigerOuvert(jour);
        EcritureComptable e = new EcritureComptable();
        e.setJournal(source.getJournal());
        e.setDateEcriture(jour);
        e.setLibelle(MoteurComptable.couper("Extourne " + source.getNumero() + " - " + source.getLibelle(), 200));
        e.setPiece(source.getPiece());
        e.setAuteur(MoteurComptable.couper(auteur, 150));
        for (LigneEcriture l : source.getLignes()) {
            MoteurComptable.ajouterLigne(e, l.getCompte(), l.getLibelle(), l.getCredit().subtract(l.getDebit()));
        }
        return reponse(moteur.enregistrer(e), libelles());
    }

    // ------------------------------------------------------------- grand livre et balance

    public record MouvementCompte(Long ecritureId, String numero, String journal, LocalDate date, String libelle, String piece,
                                  BigDecimal debit, BigDecimal credit, BigDecimal solde) {
    }

    public record CompteDuLivre(String compte, String libelle, BigDecimal ouverture, BigDecimal debit, BigDecimal credit,
                                BigDecimal cloture, List<MouvementCompte> mouvements) {
    }

    @Transactional(readOnly = true)
    public List<CompteDuLivre> grandLivre(LocalDate du, LocalDate au, String compte) {
        Map<String, String> libelles = libelles();
        Map<String, BigDecimal> ouverture = soldes(lignes.soldesAvant(du));
        Map<String, List<LigneEcriture>> parCompte = new TreeMap<>();
        for (LigneEcriture l : lignes.periode(du, au)) {
            if (compte == null || compte.isBlank() || l.getCompte().startsWith(compte)) {
                parCompte.computeIfAbsent(l.getCompte(), k -> new ArrayList<>()).add(l);
            }
        }
        List<CompteDuLivre> livre = new ArrayList<>();
        for (Map.Entry<String, List<LigneEcriture>> e : parCompte.entrySet()) {
            BigDecimal depart = ouverture.getOrDefault(e.getKey(), BigDecimal.ZERO);
            BigDecimal solde = depart;
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            List<MouvementCompte> m = new ArrayList<>();
            for (LigneEcriture l : e.getValue()) {
                solde = solde.add(l.getDebit()).subtract(l.getCredit());
                debit = debit.add(l.getDebit());
                credit = credit.add(l.getCredit());
                EcritureComptable x = l.getEcriture();
                m.add(new MouvementCompte(x.getId(), x.getNumero(), x.getJournal(), x.getDateEcriture(),
                        l.getLibelle() != null ? x.getLibelle() + " - " + l.getLibelle() : x.getLibelle(), x.getPiece(),
                        l.getDebit(), l.getCredit(), solde));
            }
            livre.add(new CompteDuLivre(e.getKey(), libelles.get(e.getKey()), depart, debit, credit, solde, m));
        }
        return livre;
    }

    public record LigneBalance(String compte, String libelle, BigDecimal ouvertureDebit, BigDecimal ouvertureCredit,
                               BigDecimal mouvementDebit, BigDecimal mouvementCredit, BigDecimal soldeDebit, BigDecimal soldeCredit) {
    }

    @Transactional(readOnly = true)
    public List<LigneBalance> balance(LocalDate du, LocalDate au) {
        Map<String, String> libelles = libelles();
        Map<String, BigDecimal> ouverture = soldes(lignes.soldesAvant(du));
        Map<String, BigDecimal[]> mouvements = new HashMap<>();
        for (Object[] t : lignes.totaux(du, au)) {
            mouvements.put((String) t[0], new BigDecimal[]{(BigDecimal) t[1], (BigDecimal) t[2]});
        }
        TreeMap<String, Boolean> tous = new TreeMap<>();
        ouverture.forEach((k, v) -> {
            if (v.signum() != 0) {
                tous.put(k, true);
            }
        });
        mouvements.keySet().forEach(k -> tous.put(k, true));
        List<LigneBalance> l = new ArrayList<>();
        for (String c : tous.keySet()) {
            BigDecimal o = ouverture.getOrDefault(c, BigDecimal.ZERO);
            BigDecimal[] m = mouvements.getOrDefault(c, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal fin = o.add(m[0]).subtract(m[1]);
            l.add(new LigneBalance(c, libelles.get(c), o.max(BigDecimal.ZERO), o.min(BigDecimal.ZERO).negate(), m[0], m[1],
                    fin.max(BigDecimal.ZERO), fin.min(BigDecimal.ZERO).negate()));
        }
        return l;
    }

    // ------------------------------------------------------------- etats financiers

    @Transactional(readOnly = true)
    public List<EtatsFinanciers.Ligne> compteDeResultat(LocalDate du, LocalDate au) {
        Map<String, BigDecimal> s = new HashMap<>();
        for (Object[] t : lignes.totaux(du, au)) {
            s.put((String) t[0], ((BigDecimal) t[1]).subtract((BigDecimal) t[2]));
        }
        return EtatsFinanciers.resultat(s);
    }

    @Transactional(readOnly = true)
    public EtatsFinanciers.Bilan bilan(LocalDate au) {
        return EtatsFinanciers.bilan(soldes(lignes.soldesAvant(au.plusDays(1))));
    }

    // ------------------------------------------------------------- TVA

    public record LigneTva(Long ecritureId, String numero, LocalDate date, String libelle, String compte, BigDecimal montant) {
    }

    public record Tva(String mois, BigDecimal collectee, BigDecimal deductible, BigDecimal aPayer, BigDecimal credit,
                      List<LigneTva> collectees, List<LigneTva> deductibles) {
    }

    @Transactional(readOnly = true)
    public Tva tva(YearMonth mois) {
        LocalDate du = mois.atDay(1);
        LocalDate au = mois.atEndOfMonth();
        List<LigneTva> collectees = new ArrayList<>();
        List<LigneTva> deductibles = new ArrayList<>();
        BigDecimal collectee = BigDecimal.ZERO;
        BigDecimal deductible = BigDecimal.ZERO;
        for (LigneEcriture l : lignes.desComptes("443%", du, au)) {
            BigDecimal m = l.getCredit().subtract(l.getDebit());
            collectee = collectee.add(m);
            collectees.add(ligneTva(l, m));
        }
        for (LigneEcriture l : lignes.desComptes("445%", du, au)) {
            BigDecimal m = l.getDebit().subtract(l.getCredit());
            deductible = deductible.add(m);
            deductibles.add(ligneTva(l, m));
        }
        BigDecimal ecart = collectee.subtract(deductible);
        return new Tva(mois.toString(), collectee, deductible, ecart.max(BigDecimal.ZERO), ecart.min(BigDecimal.ZERO).negate(),
                collectees, deductibles);
    }

    private static LigneTva ligneTva(LigneEcriture l, BigDecimal m) {
        EcritureComptable e = l.getEcriture();
        return new LigneTva(e.getId(), e.getNumero(), e.getDateEcriture(), e.getLibelle(), l.getCompte(), m);
    }

    // ------------------------------------------------------------- cloture

    public record Mois(String mois, boolean cloture, long ecritures, BigDecimal total) {
    }

    public List<Mois> mois() {
        ReglageCompta r = moteur.reglage();
        Set<String> clos = clotures.findAllByOrderByMoisAsc().stream().map(ClotureCompta::getMois).collect(Collectors.toSet());
        YearMonth courant = YearMonth.now(SourcesComptables.FUSEAU);
        YearMonth debut = YearMonth.from(r.getDateDebut());
        for (String m : clos) {
            if (YearMonth.parse(m).isBefore(debut)) {
                debut = YearMonth.parse(m);
            }
        }
        List<Mois> l = new ArrayList<>();
        for (YearMonth m = courant; !m.isBefore(debut) && l.size() < 60; m = m.minusMonths(1)) {
            List<EcritureComptable> e = ecritures.periode(m.atDay(1), m.atEndOfMonth());
            BigDecimal total = e.stream().flatMap(x -> x.getLignes().stream()).map(LigneEcriture::getDebit)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            l.add(new Mois(m.toString(), clos.contains(m.toString()), e.size(), total));
        }
        return l;
    }

    /** Clot un mois termine ; les mois d'avant doivent l'etre deja. */
    public void cloturer(YearMonth mois) {
        if (!mois.isBefore(YearMonth.now(SourcesComptables.FUSEAU))) {
            throw new BusinessException("Seul un mois termine peut etre cloture");
        }
        if (clotures.existsByMois(mois.toString())) {
            return;
        }
        ReglageCompta r = moteur.reglage();
        YearMonth precedent = mois.minusMonths(1);
        if (!precedent.isBefore(YearMonth.from(r.getDateDebut())) && !clotures.existsByMois(precedent.toString())) {
            throw new BusinessException("Cloturez d'abord " + precedent);
        }
        ClotureCompta c = new ClotureCompta();
        c.setMois(mois.toString());
        clotures.save(c);
    }

    /** Rouvre le dernier mois cloture (administrateur). */
    public void rouvrir(YearMonth mois) {
        ClotureCompta c = clotures.findByMois(mois.toString())
                .orElseThrow(() -> new BusinessException("Ce mois n'est pas cloture"));
        if (clotures.existsByMois(mois.plusMonths(1).toString())) {
            throw new BusinessException("Rouvrez d'abord " + mois.plusMonths(1));
        }
        clotures.delete(c);
    }

    void exigerOuvert(LocalDate date) {
        if (clotures.existsByMois(YearMonth.from(date).toString())) {
            throw new BusinessException("Le mois " + YearMonth.from(date) + " est cloture : aucune ecriture n'y entre plus");
        }
    }

    // ------------------------------------------------------------- rapprochement

    public record Pointage(@NotEmpty @Size(max = 2000) List<Long> lignes, LocalDate date) {
    }

    @Transactional(readOnly = true)
    public List<MouvementRapprochement> rapprochement(String compte, LocalDate du, LocalDate au) {
        if (compte == null || !compte.matches("5[0-9]{1,11}")) {
            throw new BusinessException("Choisissez un compte de tresorerie (classe 5)");
        }
        return lignes.duCompte(compte, du, au).stream().map(l -> new MouvementRapprochement(l.getId(), l.getEcriture().getNumero(),
                l.getEcriture().getDateEcriture(), l.getEcriture().getLibelle(), l.getDebit(), l.getCredit(), l.getRapprocheLe())).toList();
    }

    public record MouvementRapprochement(Long id, String numero, LocalDate date, String libelle, BigDecimal debit, BigDecimal credit,
                                         LocalDate rapprocheLe) {
    }

    public record SoldeCompte(String compte, BigDecimal solde, BigDecimal soldePointe) {
    }

    @Transactional(readOnly = true)
    public SoldeCompte soldeCompte(String compte, LocalDate au) {
        BigDecimal solde = BigDecimal.ZERO;
        BigDecimal pointe = BigDecimal.ZERO;
        for (LigneEcriture l : lignes.duCompte(compte, LocalDate.of(1900, 1, 1), au)) {
            BigDecimal m = l.getDebit().subtract(l.getCredit());
            solde = solde.add(m);
            if (l.getRapprocheLe() != null && !l.getRapprocheLe().isAfter(au)) {
                pointe = pointe.add(m);
            }
        }
        return new SoldeCompte(compte, solde, pointe);
    }

    /** Pointe les lignes avec la date du releve, ou les depointe si la date est vide. */
    public int pointer(Pointage p) {
        int n = 0;
        for (LigneEcriture l : lignes.findAllById(p.lignes())) {
            if (!l.getCompte().startsWith("5")) {
                continue;
            }
            l.setRapprocheLe(p.date());
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------- rattrapage

    /** Repasse toutes les operations de la periode : cree ce qui manque, n'ecrit rien pour ce qui est a jour. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public int rattraper(LocalDate du, LocalDate au) {
        if (au.isBefore(du) || du.plusYears(3).isBefore(au)) {
            throw new BusinessException("Periode invalide (trois ans au plus)");
        }
        int n = 0;
        for (SourcesComptables.Source<?> s : sources.toutes()) {
            for (Long id : moteur.operations(s, du, au)) {
                n += moteur.synchroniser(s.type(), id);
            }
        }
        return n;
    }

    // ------------------------------------------------------------- outils

    static Map<String, BigDecimal> soldes(List<Object[]> totaux) {
        Map<String, BigDecimal> s = new HashMap<>();
        for (Object[] t : totaux) {
            s.put((String) t[0], ((BigDecimal) t[1]).subtract((BigDecimal) t[2]));
        }
        return s;
    }
}
