package tg.parcauto.api.agence.depense;

import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.DroitsAgence;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.PermissionAgence;
import tg.parcauto.api.agence.ReglageAgence;
import tg.parcauto.api.agence.ReglageAgenceRepository;
import tg.parcauto.api.agence.caisse.SessionCaisseService;
import tg.parcauto.api.agence.cloture.VerrouJournee;
import tg.parcauto.api.agence.tresorerie.CompteAgence;
import tg.parcauto.api.agence.tresorerie.CompteAgenceRepository;
import tg.parcauto.api.agence.tresorerie.Ecriture;
import tg.parcauto.api.agence.tresorerie.NatureEcriture;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.SpecificationUtils;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Depenses des agences : saisie, liste et annulation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DepenseAgenceService {

    private final DepenseAgenceRepository repository;
    private final CategorieDepenseAgenceRepository categories;
    private final ChargeRecurrenteRepository recurrentes;
    private final PerimetreAgence perimetre;
    private final DroitsAgence droits;
    private final CompteAgenceRepository comptes;
    private final RegistreService registre;
    private final SessionCaisseService sessions;
    private final ReglageAgenceRepository reglages;
    private final VerrouJournee verrou;
    private final NumerotationService numerotation;
    private final AuditAgenceService audit;
    private final CompteDepenseAgenceService comptesDepense;

    public record Requete(@NotNull Long agenceId, @NotNull Long categorieId, @NotBlank @Size(max = 255) String libelle,
                          @NotNull @Positive Long montant, Long compteId, @Size(max = 150) String beneficiaire,
                          @Size(max = 80) String reference, @Size(max = 500) String observations,
                          /** Charge recurrente reglee, et mois concerne (AAAA-MM, le mois courant par defaut). */
                          Long recurrenteId, @Size(max = 7) String periode) {
    }

    public record DepenseDto(Long id, String numero, Long agenceId, String agenceNom, Long categorieId, String categorieNom,
                             String libelle, long montant, LocalDate journee, Instant dateDepense, Long compteId,
                             String compteNom, String beneficiaire, String reference, Long recurrenteId, String periode,
                             String observations, String justificatifNom, DepenseAgence.Statut statut, String auteurNom,
                             Instant annuleeLe, String annuleeParNom, String motifAnnulation, boolean annulable,
                             /** Circuit de validation des depenses de caisse. */
                             String viseeParNom, Instant viseeLe, String approuveeParNom, Instant approuveeLe,
                             String refuseeParNom, Instant refuseeLe, String motifRefus,
                             /** L'utilisateur peut viser (superviseur) ou approuver (administrateur) cette depense. */
                             boolean validable) {
    }

    public record Filtres(Long agenceId, LocalDate du, LocalDate au, Long categorieId, DepenseAgence.Statut statut, String q) {
    }

    public DepenseDto creer(Requete r, UtilisateurPrincipal auteur) {
        Agence agence = perimetre.exiger(r.agenceId());
        CategorieDepenseAgence categorie = categories.findById(r.categorieId())
                .orElseThrow(() -> ResourceNotFoundException.of("Catégorie", r.categorieId()));
        if (!categorie.isActif()) {
            throw new BusinessException("La catégorie " + categorie.getNom() + " est désactivée");
        }
        if (r.recurrenteId() != null && CompteDepenseAgenceService.caissierSeul()) {
            throw new BusinessException("Les charges récurrentes (loyer, électricité...) sont réglées par le superviseur ou l'administrateur");
        }
        CompteAgence compte = comptesDepense.compteDebite(agence, r.compteId(), r.montant(), auteur);
        DepenseAgence d = new DepenseAgence();
        if (r.recurrenteId() != null) {
            ChargeRecurrente modele = recurrente(r.recurrenteId(), agence);
            String periode = r.periode() == null || r.periode().isBlank()
                    ? YearMonth.from(registre.journee(Instant.now())).toString() : YearMonth.parse(r.periode().trim()).toString();
            if (repository.dejaReglee(modele.getId(), periode)) {
                throw new BusinessException(modele.getLibelle() + " est déjà réglée pour " + SyntheseDepenseAgenceService.libelleMois(YearMonth.parse(periode)));
            }
            d.setRecurrenteId(modele.getId());
            d.setPeriode(periode);
        }
        return enregistrer(d, agence, categorie, r.libelle().trim(), r.montant(), compte, r.beneficiaire(), r.reference(),
                r.observations(), auteur);
    }

    DepenseDto enregistrer(DepenseAgence d, Agence agence, CategorieDepenseAgence categorie, String libelle, long montant,
                                   CompteAgence compte, String beneficiaire, String reference, String observations,
                                   UtilisateurPrincipal auteur) {
        Instant maintenant = Instant.now();
        d.setAgenceId(agence.getId());
        d.setNumero(numerotation.prochainNumero("DPA"));
        d.setCategorieId(categorie.getId());
        d.setLibelle(libelle);
        d.setMontant(montant);
        d.setJournee(registre.journee(maintenant));
        d.setDateDepense(maintenant);
        d.setCompteId(compte.getId());
        d.setBeneficiaire(texte(beneficiaire));
        d.setReference(texte(reference));
        d.setObservations(texte(observations));
        d.setAuteurId(auteur.getId());
        d.setAuteurNom(auteur.getNomComplet());
        DepenseAgence.Statut attente = etapeInitiale(compte);
        if (attente == null) {
            d = repository.save(d);
            ecrire(d, compte.getId(), categorie.getNom());
            return versDto(d, contexte());
        }
        // Rien n'est ecrit au registre avant l'approbation de l'administrateur.
        long disponible = compte.getSolde() + compte.getDecouvertAutorise();
        if (montant > disponible) {
            throw new BusinessException(compte.getLibelle() + " insuffisant : il manque " + RegistreService.francs(montant - disponible)
                    + " (solde disponible " + RegistreService.francs(disponible) + ")");
        }
        d.setStatut(attente);
        if (attente == DepenseAgence.Statut.ATTENTE_ADMIN) {
            d.setViseeParNom(auteur.getNomComplet());
            d.setViseeLe(maintenant);
        }
        d = repository.save(d);
        audit.tracer(agence.getId(), "CREATION", "DEPENSE", d.getId(), "Dépense " + d.getNumero() + " de "
                + RegistreService.francs(montant) + " en attente de validation (" + libelleAttente(attente) + ")", null, attente.name());
        return versDto(d, contexte());
    }

    void ecrire(DepenseAgence d, Long compteId, String categorieNom) {
        Ecriture e = registre.enregistrer(new RegistreService.Entete(d.getAgenceId(), NatureEcriture.DEPENSE,
                d.getNumero() + " - " + categorieNom + " : " + d.getLibelle(), null, "DEPENSE", d.getId()),
                List.of(RegistreService.Mouvement.de(compteId, -d.getMontant())));
        d.setEcritureId(e.getId());
    }

    /**
     * Etape par laquelle commence une depense : nulle (prise en compte tout de suite)
     * sans le reglage, hors caisse ou pour l'administrateur ; le visa du superviseur
     * pour un caissier ; l'administrateur pour une depense saisie par un superviseur.
     */
    private DepenseAgence.Statut etapeInitiale(CompteAgence compte) {
        boolean reglage = reglages.findFirstByOrderByIdAsc().map(ReglageAgence::isValidationDepensesCaisse).orElse(false);
        // Toute depense d'un non-administrateur passe par le circuit, quel que soit le compte : sinon un
        // virement caisse -> banque sous le seuil puis une depense sur la banque echappe au visa.
        if (!reglage || DroitsAgence.estAdministrateur()) {
            return null;
        }
        return CompteDepenseAgenceService.caissierSeul() ? DepenseAgence.Statut.ATTENTE_SUPERVISEUR : DepenseAgence.Statut.ATTENTE_ADMIN;
    }

    private static String libelleAttente(DepenseAgence.Statut s) {
        return s == DepenseAgence.Statut.ATTENTE_SUPERVISEUR ? "visa du superviseur" : "approbation de l'administrateur";
    }

    public DepenseDto annuler(Long id, String motif, UtilisateurPrincipal auteur) {
        DepenseAgence d = charger(id);
        perimetre.exiger(d.getAgenceId());
        if (d.getStatut() != DepenseAgence.Statut.VALIDEE) {
            throw new BusinessException("La dépense " + d.getNumero() + " est déjà annulée");
        }
        if (motif == null || motif.isBlank()) {
            throw new BusinessException("Le motif de l'annulation est obligatoire");
        }
        verrou.exigerOuverte(d.getAgenceId(), d.getJournee(), "l'annulation de " + d.getNumero());
        sessions.exigerCaisseOuverte(d.getCompteId(), d.getApprouveeLe() != null ? d.getApprouveeLe() : d.getDateDepense(),
                "l'annulation de " + d.getNumero());
        Ecriture inverse = registre.contrePasser(d.getEcritureId(), motif.trim());
        d.setStatut(DepenseAgence.Statut.ANNULEE);
        d.setAnnulationEcritureId(inverse.getId());
        d.setAnnuleeLe(Instant.now());
        d.setAnnuleeParNom(auteur.getNomComplet());
        d.setMotifAnnulation(motif.trim());
        audit.tracer(d.getAgenceId(), "ANNULATION", "DEPENSE", d.getId(), "Dépense " + d.getNumero() + " annulée (" + motif.trim() + ")",
                "VALIDEE", "ANNULEE");
        return versDto(d, contexte());
    }

    @Transactional(readOnly = true)
    public DepenseDto detail(Long id) {
        DepenseAgence d = charger(id);
        perimetre.exiger(d.getAgenceId());
        return versDto(d, contexte());
    }

    public Page<DepenseDto> lister(Filtres f, Pageable pageable) {
        Specification<DepenseAgence> spec = specification(f);
        Pageable trie = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "dateDepense").and(Sort.by(Sort.Direction.DESC, "id")));
        Contexte ctx = contexte();
        return repository.findAll(spec, trie).map(d -> versDto(d, ctx));
    }

    /** Depenses visibles selon les filtres ; un caissier ne voit que les siennes. */
    Specification<DepenseAgence> specification(Filtres f) {
        Set<Long> agences = agences(f.agenceId());
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(agences.isEmpty() ? cb.disjunction() : root.get("agenceId").in(agences));
            if (CompteDepenseAgenceService.caissierSeul()) {
                p.add(cb.equal(root.get("auteurId"), moi()));
            }
            if (f.du() != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("journee"), f.du()));
            }
            if (f.au() != null) {
                p.add(cb.lessThanOrEqualTo(root.get("journee"), f.au()));
            }
            if (f.categorieId() != null) {
                p.add(cb.equal(root.get("categorieId"), f.categorieId()));
            }
            if (f.statut() != null) {
                p.add(cb.equal(root.get("statut"), f.statut()));
            }
            if (SpecificationUtils.renseigne(f.q())) {
                String motif = SpecificationUtils.motif(f.q());
                p.add(cb.or(cb.like(cb.lower(root.get("numero")), motif), cb.like(cb.lower(root.get("libelle")), motif),
                        cb.like(cb.lower(cb.coalesce(root.get("beneficiaire"), "")), motif)));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    ChargeRecurrente recurrente(Long id, Agence agence) {
        ChargeRecurrente r = recurrentes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Charge récurrente", id));
        if (!r.getAgenceId().equals(agence.getId())) {
            throw new BusinessException("La charge " + r.getLibelle() + " n'appartient pas à l'agence " + agence.getNom());
        }
        return r;
    }

    private static Long moi() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof UtilisateurPrincipal u ? u.getId() : -1L;
    }

    DepenseAgence charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Dépense", id));
    }

    record Contexte(Map<Long, String> agences, Map<Long, String> categories, Map<Long, String> comptes, boolean annulation,
                            boolean visa, boolean admin, Long moi) {
    }

    Contexte contexte() {
        List<Agence> visibles = perimetre.visibles();
        return new Contexte(visibles.stream().collect(Collectors.toMap(Agence::getId, Agence::getNom)),
                categories.findAll().stream().collect(Collectors.toMap(CategorieDepenseAgence::getId, CategorieDepenseAgence::getNom)),
                comptes.findByAgenceIdIn(visibles.stream().map(Agence::getId).toList()).stream()
                        .collect(Collectors.toMap(CompteAgence::getId, CompteAgence::getLibelle)),
                droits.courants().contains(PermissionAgence.DEPENSE_ANNULER),
                droits.courants().contains(PermissionAgence.DEPENSE_VALIDER), DroitsAgence.estAdministrateur(), moi());
    }

    static DepenseDto versDto(DepenseAgence d, Contexte ctx) {
        return new DepenseDto(d.getId(), d.getNumero(), d.getAgenceId(), ctx.agences().get(d.getAgenceId()), d.getCategorieId(),
                ctx.categories().get(d.getCategorieId()), d.getLibelle(), d.getMontant(), d.getJournee(), d.getDateDepense(),
                d.getCompteId(), ctx.comptes().get(d.getCompteId()), d.getBeneficiaire(), d.getReference(), d.getRecurrenteId(),
                d.getPeriode(), d.getObservations(), d.getJustificatifNom(), d.getStatut(), d.getAuteurNom(), d.getAnnuleeLe(),
                d.getAnnuleeParNom(), d.getMotifAnnulation(), ctx.annulation() && d.getStatut() == DepenseAgence.Statut.VALIDEE,
                d.getViseeParNom(), d.getViseeLe(), d.getApprouveeParNom(), d.getApprouveeLe(), d.getRefuseeParNom(),
                d.getRefuseeLe(), d.getMotifRefus(),
                ctx.admin() ? d.getStatut().enAttente()
                        : ctx.visa() && d.getStatut() == DepenseAgence.Statut.ATTENTE_SUPERVISEUR && !d.getAuteurId().equals(ctx.moi()));
    }

    private static String texte(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private Set<Long> agences(Long agenceId) {
        return agenceId != null ? Set.of(perimetre.exiger(agenceId).getId())
                : perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet());
    }
}
