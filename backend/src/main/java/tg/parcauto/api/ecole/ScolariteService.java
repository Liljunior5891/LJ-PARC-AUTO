package tg.parcauto.api.ecole;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.personne.PersonnesExamenService;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.AnneeScolaireRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Scolarite : frais de l'annee, inscriptions, echeancier, encaissements, impayes et relances. */
@Service
@RequiredArgsConstructor
@Transactional
public class ScolariteService {

    static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");
    private static final String ANNULEE = "ANNULEE";
    private static final DateTimeFormatter MOIS = DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.FRENCH);

    private final FraisScolariteRepository frais;
    private final InscriptionEcoleRepository inscriptions;
    private final PaiementScolariteRepository paiements;
    private final PaiementEcoleEnLigneRepository paiementsEnLigne;
    private final AbonnementEcoleRepository abonnements;
    private final ServiceEcoleRepository services;
    private final EleveRepository eleves;
    private final ClasseRepository classes;
    private final AnneeScolaireRepository annees;
    private final PersonnesExamenService personnes;
    private final NumerotationService numerotation;
    private final ReglagesEcoleService reglages;

    // ------------------------------------------------------------- frais

    public record FraisRequete(@NotNull Long anneeId, Long classeId, @NotBlank @Size(max = 120) String libelle,
                               @NotNull @Positive BigDecimal montant, LocalDate echeance, boolean nouveauxSeulement,
                               int ordre, boolean actif) {
    }

    public record FraisVue(Long id, Long anneeId, Long classeId, String classe, String libelle, BigDecimal montant,
                           LocalDate echeance, boolean nouveauxSeulement, int ordre, boolean actif) {
    }

    @Transactional(readOnly = true)
    public List<FraisVue> frais(Long anneeId) {
        Map<Long, String> noms = nomsClasses();
        return frais.findByAnneeIdOrderByOrdreAscIdAsc(anneeId).stream()
                .map(f -> new FraisVue(f.getId(), f.getAnneeId(), f.getClasseId(), f.getClasseId() == null ? null : noms.get(f.getClasseId()),
                        f.getLibelle(), f.getMontant(), f.getEcheance(), f.isNouveauxSeulement(), f.getOrdre(), f.isActif()))
                .toList();
    }

    public FraisVue enregistrerFrais(Long id, FraisRequete r) {
        AnneeScolaire annee = annees.findById(r.anneeId()).orElseThrow(() -> new ResourceNotFoundException("Annee introuvable"));
        if (r.classeId() != null) {
            Classe c = classe(r.classeId());
            if (!r.anneeId().equals(c.getAnneeId())) {
                throw new BusinessException("Cette classe n'appartient pas a l'annee choisie");
            }
        }
        FraisScolarite f = id == null ? new FraisScolarite()
                : frais.findById(id).orElseThrow(() -> new ResourceNotFoundException("Frais introuvables"));
        f.setEtablissementId(annee.getEtablissementId());
        f.setAnneeId(r.anneeId());
        f.setClasseId(r.classeId());
        f.setLibelle(r.libelle().trim());
        f.setMontant(r.montant());
        f.setEcheance(r.echeance());
        f.setNouveauxSeulement(r.nouveauxSeulement());
        f.setOrdre(r.ordre());
        f.setActif(r.actif());
        Long cree = frais.save(f).getId();
        return frais(r.anneeId()).stream().filter(x -> x.id().equals(cree)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------- inscriptions

    public record NouvelEleve(@NotBlank @Size(max = 80) String nom, @Size(max = 80) String prenom,
                              @Pattern(regexp = "^[FM]?$") String sexe, LocalDate dateNaissance,
                              @Size(max = 120) String nomParent, @Size(max = 30) String telephoneParent,
                              @Size(max = 30) String matricule) {
    }

    public record InscriptionRequete(Long eleveId, @Valid NouvelEleve nouvelEleve, @NotNull Long classeId,
                                     LocalDate dateInscription, boolean redoublant,
                                     @PositiveOrZero BigDecimal remise, @Size(max = 200) String motifRemise) {
    }

    public record Echeance(String libelle, LocalDate echeance, BigDecimal montant, BigDecimal paye, BigDecimal reste,
                           boolean enRetard) {
    }

    public record Situation(BigDecimal du, BigDecimal paye, BigDecimal reste, BigDecimal enRetard, List<Echeance> echeances) {
    }

    public record InscriptionVue(Long id, String numero, Long eleveId, String matricule, String eleve, String sexe,
                                 String nomParent, String telephoneParent, Long anneeId, Long classeId, String classe,
                                 LocalDate dateInscription, boolean nouveau, boolean redoublant, BigDecimal remise,
                                 String motifRemise, String statut, String decision, Situation situation,
                                 String motDePasseEleve) {
    }

    @Transactional(readOnly = true)
    public List<InscriptionVue> inscriptions(Long anneeId, Long classeId, String recherche, boolean impayesSeulement) {
        List<InscriptionEcole> liste = inscriptions.findByAnneeIdAndStatutNot(anneeId, ANNULEE).stream()
                .filter(i -> classeId == null || i.getClasseId().equals(classeId)).toList();
        Map<Long, Eleve> parId = eleves.findAllById(liste.stream().map(InscriptionEcole::getEleveId).toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, e -> e));
        String q = recherche == null ? "" : recherche.trim().toLowerCase();
        Contexte ctx = contexte(liste);
        return liste.stream()
                .map(i -> vue(i, parId.get(i.getEleveId()), ctx, null))
                .filter(v -> q.isEmpty() || v.eleve().toLowerCase().contains(q) || v.matricule().toLowerCase().contains(q)
                        || (v.telephoneParent() != null && v.telephoneParent().contains(q)))
                .filter(v -> !impayesSeulement || v.situation().reste().signum() > 0)
                .sorted(Comparator.comparing(InscriptionVue::classe, Comparator.nullsLast(String::compareTo)).thenComparing(InscriptionVue::eleve))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InscriptionVue> vues(List<InscriptionEcole> liste) {
        Map<Long, Eleve> parId = eleves.findAllById(liste.stream().map(InscriptionEcole::getEleveId).distinct().toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, e -> e));
        Contexte ctx = contexte(liste);
        return liste.stream().map(i -> vue(i, parId.get(i.getEleveId()), ctx, null)).toList();
    }

    @Transactional(readOnly = true)
    public InscriptionVue inscription(Long id) {
        InscriptionEcole i = charger(id);
        return vue(i, eleves.findById(i.getEleveId()).orElseThrow(), contexte(List.of(i)), null);
    }

    public InscriptionVue inscrire(InscriptionRequete r) {
        Classe classe = classe(r.classeId());
        if (classe.getAnneeId() == null) {
            throw new BusinessException("La classe n'est rattachee a aucune annee scolaire");
        }
        Eleve eleve;
        String motDePasse = null;
        boolean nouveau;
        if (r.eleveId() != null) {
            eleve = eleves.findById(r.eleveId()).orElseThrow(() -> new ResourceNotFoundException("Eleve introuvable"));
            if (!eleve.getEtablissementId().equals(classe.getEtablissementId())) {
                throw new BusinessException("Cet eleve appartient a un autre etablissement");
            }
            nouveau = inscriptions.findByEleveIdOrderByIdDesc(eleve.getId()).stream().noneMatch(i -> !ANNULEE.equals(i.getStatut()));
        } else if (r.nouvelEleve() != null) {
            NouvelEleve n = r.nouvelEleve();
            PersonnesExamenService.EleveAvecMotDePasse cree = personnes.creerEleve(new PersonnesExamenService.EleveRequete(
                    classe.getEtablissementId(), classe.getId(), n.matricule(), n.nom(), n.prenom(), n.sexe(), n.dateNaissance(),
                    null, null, n.nomParent(), n.telephoneParent(), false, true));
            eleve = eleves.findById(cree.eleve().id()).orElseThrow();
            motDePasse = cree.motDePasse();
            nouveau = true;
        } else {
            throw new BusinessException("Choisissez un eleve ou saisissez sa fiche");
        }
        if (inscriptions.findFirstByEleveIdAndAnneeIdAndStatutNot(eleve.getId(), classe.getAnneeId(), ANNULEE).isPresent()) {
            throw new BusinessException(eleve.nomComplet() + " est deja inscrit(e) cette annee");
        }
        InscriptionEcole i = new InscriptionEcole();
        i.setNumero(numerotation.prochainNumero("INS"));
        i.setEleveId(eleve.getId());
        i.setAnneeId(classe.getAnneeId());
        i.setClasseId(classe.getId());
        i.setDateInscription(r.dateInscription() == null ? LocalDate.now(FUSEAU) : r.dateInscription());
        i.setNouveau(nouveau);
        i.setRedoublant(r.redoublant());
        i.setRemise(r.remise() == null ? BigDecimal.ZERO : r.remise());
        i.setMotifRemise(vide(r.motifRemise()) ? null : r.motifRemise().trim());
        i = inscriptions.save(i);
        suivreClasse(eleve, classe);
        eleve.setActif(true);
        return vue(i, eleve, contexte(List.of(i)), motDePasse);
    }

    public record Modification(@NotNull Long classeId, boolean redoublant, @PositiveOrZero BigDecimal remise,
                               @Size(max = 200) String motifRemise, @Pattern(regexp = "^(ACTIVE|PARTI)$") String statut) {
    }

    public InscriptionVue modifier(Long id, Modification r) {
        InscriptionEcole i = charger(id);
        Classe c = classe(r.classeId());
        if (!c.getAnneeId().equals(i.getAnneeId())) {
            throw new BusinessException("Changez de classe dans la meme annee scolaire");
        }
        i.setClasseId(c.getId());
        i.setRedoublant(r.redoublant());
        i.setRemise(r.remise() == null ? BigDecimal.ZERO : r.remise());
        i.setMotifRemise(vide(r.motifRemise()) ? null : r.motifRemise().trim());
        if (r.statut() != null) {
            i.setStatut(r.statut());
        }
        Eleve e = eleves.findById(i.getEleveId()).orElseThrow();
        suivreClasse(e, c);
        return vue(i, e, contexte(List.of(i)), null);
    }

    /**
     * La classe de l'annee en cours devient celle de l'eleve (Nova Examen la lit aussi). Une inscription
     * pour une autre annee attend son ouverture : StructureService la reprend quand l'annee devient courante.
     */
    private void suivreClasse(Eleve e, Classe c) {
        if (e.getClasseId() == null || annees.findById(c.getAnneeId()).filter(AnneeScolaire::isCourante).isPresent()) {
            e.setClasseId(c.getId());
        }
    }

    /** Erreur de saisie : l'inscription disparait des listes, a condition qu'aucun paiement ne la touche. */
    public void annuler(Long id) {
        InscriptionEcole i = verrouiller(id);
        if (paiementsEnLigne.existsByInscriptionIdAndStatut(id, EnLigneEcoleService.ATTENTE)) {
            throw new BusinessException("Un parent est en train de payer cette inscription par mobile money : attendez la confirmation"
                    + " ou l'expiration (2 h au plus)");
        }
        if (paiements.findByInscriptionIdOrderByDatePaiementAscIdAsc(id).stream().anyMatch(p -> "VALIDE".equals(p.getStatut()))) {
            throw new BusinessException("Des paiements sont enregistres : annulez-les d'abord, ou marquez l'eleve parti");
        }
        i.setStatut(ANNULEE);
    }

    // ------------------------------------------------------------- paiements

    public record PaiementRequete(@NotNull Long inscriptionId, @NotNull @Positive BigDecimal montant, LocalDate datePaiement,
                                  @NotNull @Pattern(regexp = "^(ESPECES|MOBILE_MONEY|VIREMENT|CHEQUE)$") String mode,
                                  @Size(max = 80) String reference, @Size(max = 150) String payeur) {
    }

    public record PaiementVue(Long id, String numero, Long inscriptionId, String eleve, String matricule, String classe,
                              BigDecimal montant, LocalDate datePaiement, String mode, String reference, String payeur,
                              String auteur, String statut, String motifAnnulation, BigDecimal resteApres) {
    }

    public PaiementVue encaisser(PaiementRequete r, String auteur) {
        // Verrou : deux encaissements simultanes ne depassent pas a eux deux le reste a payer.
        InscriptionEcole i = verrouiller(r.inscriptionId());
        if (!"ACTIVE".equals(i.getStatut())) {
            throw new BusinessException("Cette inscription n'est plus active");
        }
        Situation s = situation(i, contexte(List.of(i)));
        if (r.montant().compareTo(s.reste()) > 0) {
            throw new BusinessException("Le montant depasse le reste a payer (" + s.reste().toPlainString() + " F)");
        }
        LocalDate date = r.datePaiement() == null ? LocalDate.now(FUSEAU) : r.datePaiement();
        if (date.isAfter(LocalDate.now(FUSEAU))) {
            throw new BusinessException("La date du paiement ne peut pas etre dans le futur");
        }
        return enregistrer(i, s, r.montant(), date, r.mode(), r.reference(), r.payeur(), auteur);
    }

    /** Argent deja recu par mobile money : enregistre meme si le reste a payer a baisse entre-temps. */
    Long encaisserEnLigne(Long inscriptionId, BigDecimal montant, String reference, String payeur) {
        InscriptionEcole i = verrouiller(inscriptionId);
        return enregistrer(i, situation(i, contexte(List.of(i))), montant, LocalDate.now(FUSEAU), "MOBILE_MONEY", reference, payeur,
                "Paiement en ligne").id();
    }

    private PaiementVue enregistrer(InscriptionEcole i, Situation s, BigDecimal montant, LocalDate date, String mode, String reference,
                                    String payeur, String auteur) {
        PaiementScolarite p = new PaiementScolarite();
        p.setNumero(numerotation.prochainNumero("SCO"));
        p.setInscriptionId(i.getId());
        p.setMontant(montant);
        p.setDatePaiement(date);
        p.setMode(mode);
        p.setReference(vide(reference) ? null : reference.trim());
        p.setPayeur(vide(payeur) ? null : payeur.trim());
        p.setAuteur(auteur);
        p = paiements.save(p);
        Eleve e = eleves.findById(i.getEleveId()).orElseThrow();
        BigDecimal reste = s.reste().subtract(montant).max(BigDecimal.ZERO);
        if (reglages.reglage().isNotifierPaiements()) {
            reglages.prevenirParent(e, "Recu " + p.getNumero() + " : " + montant(montant) + " F recus pour la scolarite de "
                    + e.nomComplet() + ". Reste a payer : " + montant(reste) + " F.", "ECOLE_PAIEMENT");
        }
        return paiementVue(p, i, e, reste);
    }

    public PaiementVue annulerPaiement(Long id, String motif, String auteur) {
        PaiementScolarite p = paiements.findById(id).orElseThrow(() -> new ResourceNotFoundException("Paiement introuvable"));
        if (!"VALIDE".equals(p.getStatut())) {
            throw new BusinessException("Ce paiement est deja annule");
        }
        if (vide(motif)) {
            throw new BusinessException("Indiquez le motif de l'annulation");
        }
        p.setStatut("ANNULE");
        p.setAnnuleLe(Instant.now());
        p.setAnnulePar(auteur);
        p.setMotifAnnulation(motif.trim());
        InscriptionEcole i = charger(p.getInscriptionId());
        return paiementVue(p, i, eleves.findById(i.getEleveId()).orElseThrow(), null);
    }

    @Transactional(readOnly = true)
    public List<PaiementVue> paiementsDe(Long inscriptionId) {
        InscriptionEcole i = charger(inscriptionId);
        Eleve e = eleves.findById(i.getEleveId()).orElseThrow();
        return paiements.findByInscriptionIdOrderByDatePaiementAscIdAsc(inscriptionId).stream()
                .map(p -> paiementVue(p, i, e, null)).toList();
    }

    /** Journal des encaissements d'une periode (caisse de l'ecole). */
    @Transactional(readOnly = true)
    public List<PaiementVue> journal(LocalDate du, LocalDate au) {
        List<PaiementScolarite> liste = paiements.findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(du, au);
        Map<Long, InscriptionEcole> ins = inscriptions.findAllById(liste.stream().map(PaiementScolarite::getInscriptionId).distinct().toList())
                .stream().collect(Collectors.toMap(InscriptionEcole::getId, x -> x));
        Map<Long, Eleve> el = eleves.findAllById(ins.values().stream().map(InscriptionEcole::getEleveId).toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, x -> x));
        return liste.stream().map(p -> {
            InscriptionEcole i = ins.get(p.getInscriptionId());
            return paiementVue(p, i, el.get(i.getEleveId()), null);
        }).toList();
    }

    /** Relance WhatsApp des parents dont l'enfant a un retard de paiement ; renvoie le nombre de messages. */
    public int relancer(Long anneeId, Long classeId) {
        int n = 0;
        for (InscriptionVue v : inscriptions(anneeId, classeId, null, true)) {
            if (v.situation().enRetard().signum() <= 0 || !"ACTIVE".equals(v.statut()) || vide(v.telephoneParent())) {
                continue;
            }
            Eleve e = eleves.findById(v.eleveId()).orElseThrow();
            reglages.prevenirParent(e, "Rappel de scolarite pour " + v.eleve() + " (" + v.classe() + ") : " + montant(v.situation().enRetard())
                    + " F sont echus et non payes. Reste a payer sur l'annee : " + montant(v.situation().reste()) + " F.", "ECOLE_RELANCE");
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------- calcul

    /** Frais actifs de chaque annee, charges une fois pour une liste d'inscriptions. */
    record Contexte(Map<Long, List<FraisScolarite>> fraisParAnnee, Map<Long, List<FraisScolarite>> services, Map<Long, BigDecimal> payes,
                    Map<Long, String> classes) {
    }

    Contexte contexte(List<InscriptionEcole> liste) {
        Map<Long, List<FraisScolarite>> f = frais.findByAnneeIdInAndActifTrue(liste.stream().map(InscriptionEcole::getAnneeId).distinct().toList())
                .stream().collect(Collectors.groupingBy(FraisScolarite::getAnneeId));
        Map<Long, BigDecimal> payes = new HashMap<>();
        for (PaiementScolarite p : paiements.findByInscriptionIdInAndStatut(liste.stream().map(InscriptionEcole::getId).toList(), "VALIDE")) {
            payes.merge(p.getInscriptionId(), p.getMontant(), BigDecimal::add);
        }
        Map<Long, List<FraisScolarite>> s = new HashMap<>();
        List<AbonnementEcole> abonnes = abonnements.findByInscriptionIdIn(liste.stream().map(InscriptionEcole::getId).toList());
        Map<Long, String> nomsServices = services.findAllById(abonnes.stream().map(AbonnementEcole::getServiceId).distinct().toList()).stream()
                .collect(Collectors.toMap(ServiceEcole::getId, ServiceEcole::getNom));
        abonnes.forEach(a -> s.computeIfAbsent(a.getInscriptionId(), k -> new ArrayList<>())
                .addAll(echeancesDe(a, nomsServices.get(a.getServiceId()))));
        return new Contexte(f, s, payes, nomsClasses());
    }

    Situation situation(InscriptionEcole i, Contexte ctx) {
        List<FraisScolarite> dus = new ArrayList<>(ctx.fraisParAnnee().getOrDefault(i.getAnneeId(), List.of()).stream()
                .filter(f -> f.getClasseId() == null || f.getClasseId().equals(i.getClasseId()))
                .filter(f -> !f.isNouveauxSeulement() || i.isNouveau())
                .toList());
        dus.addAll(ctx.services().getOrDefault(i.getId(), List.of()));
        return echeancier(dus, i.getRemise(), ctx.payes().getOrDefault(i.getId(), BigDecimal.ZERO), LocalDate.now(FUSEAU));
    }

    /** Cantine, transport... : une echeance par mois commence, ou une seule pour un forfait. */
    static List<FraisScolarite> echeancesDe(AbonnementEcole a, String service) {
        List<FraisScolarite> l = new ArrayList<>();
        LocalDate date = a.getDebut();
        for (int k = 1; a.getMontant().signum() > 0 && !date.isAfter(a.getFin()); k++) {
            FraisScolarite f = new FraisScolarite();
            f.setLibelle(a.isMensuel() ? service + " - " + date.format(MOIS) : service);
            f.setMontant(a.getMontant());
            f.setEcheance(date);
            f.setOrdre(1000);
            l.add(f);
            if (!a.isMensuel()) {
                break;
            }
            date = a.getDebut().plusMonths(k);
        }
        return l;
    }

    /**
     * Echeancier : la remise s'impute sur les dernieres echeances, les paiements
     * sur les premieres. Une echeance passee et pas entierement payee est en retard.
     */
    static Situation echeancier(List<FraisScolarite> dus, BigDecimal remise, BigDecimal paye, LocalDate aujourdhui) {
        List<FraisScolarite> tries = new ArrayList<>(dus);
        tries.sort(Comparator.comparing(FraisScolarite::getEcheance, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingInt(FraisScolarite::getOrdre));
        BigDecimal[] nets = new BigDecimal[tries.size()];
        BigDecimal resteRemise = remise == null ? BigDecimal.ZERO : remise;
        for (int k = tries.size() - 1; k >= 0; k--) {
            BigDecimal m = tries.get(k).getMontant();
            BigDecimal impute = resteRemise.min(m);
            nets[k] = m.subtract(impute);
            resteRemise = resteRemise.subtract(impute);
        }
        BigDecimal disponible = paye;
        BigDecimal du = BigDecimal.ZERO;
        BigDecimal retard = BigDecimal.ZERO;
        List<Echeance> echeances = new ArrayList<>();
        for (int k = 0; k < tries.size(); k++) {
            FraisScolarite f = tries.get(k);
            BigDecimal p = disponible.min(nets[k]);
            disponible = disponible.subtract(p);
            BigDecimal reste = nets[k].subtract(p);
            boolean enRetard = reste.signum() > 0 && f.getEcheance() != null && f.getEcheance().isBefore(aujourdhui);
            if (enRetard) {
                retard = retard.add(reste);
            }
            du = du.add(nets[k]);
            echeances.add(new Echeance(f.getLibelle(), f.getEcheance(), nets[k], p, reste, enRetard));
        }
        return new Situation(du, paye, du.subtract(paye).max(BigDecimal.ZERO), retard, echeances);
    }

    private InscriptionVue vue(InscriptionEcole i, Eleve e, Contexte ctx, String motDePasse) {
        return new InscriptionVue(i.getId(), i.getNumero(), e.getId(), e.getMatricule(), e.nomComplet(), e.getSexe(), e.getNomParent(),
                e.getTelephoneParent(), i.getAnneeId(), i.getClasseId(), ctx.classes().get(i.getClasseId()), i.getDateInscription(),
                i.isNouveau(), i.isRedoublant(), i.getRemise(), i.getMotifRemise(), i.getStatut(), i.getDecision(), situation(i, ctx), motDePasse);
    }

    private PaiementVue paiementVue(PaiementScolarite p, InscriptionEcole i, Eleve e, BigDecimal resteApres) {
        return new PaiementVue(p.getId(), p.getNumero(), i.getId(), e.nomComplet(), e.getMatricule(), nomsClasses().get(i.getClasseId()),
                p.getMontant(), p.getDatePaiement(), p.getMode(), p.getReference(), p.getPayeur(), p.getAuteur(), p.getStatut(),
                p.getMotifAnnulation(), resteApres);
    }

    private InscriptionEcole verrouiller(Long id) {
        return inscriptions.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
    }

    InscriptionEcole charger(Long id) {
        return inscriptions.findById(id).orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
    }

    private Classe classe(Long id) {
        return classes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Classe introuvable"));
    }

    Map<Long, String> nomsClasses() {
        return classes.findAll().stream().collect(Collectors.toMap(Classe::getId, Classe::getNom));
    }

    static String montant(BigDecimal m) {
        return String.format(java.util.Locale.FRANCE, "%,.0f", m).replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    static boolean vide(String s) {
        return s == null || s.isBlank();
    }
}
