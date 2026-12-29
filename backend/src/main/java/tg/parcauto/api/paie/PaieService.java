package tg.parcauto.api.paie;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.EmployePresence;
import tg.parcauto.api.presence.EmployePresenceRepository;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Personnel, avances sur salaire et reglages de la paie. */
@Service
@RequiredArgsConstructor
@Transactional
public class PaieService {

    private final EmployePaieRepository employes;
    private final AvancePaieRepository avances;
    private final BulletinPaieRepository bulletins;
    private final ReglagePaieRepository reglages;
    private final CotisationPaieRepository cotisations;
    private final TrancheIrppRepository tranches;
    private final EmployePresenceRepository employesPresence;
    private final UtilisateurRepository utilisateurs;
    private final NumerotationService numerotation;

    // ------------------------------------------------------------- employes

    public record ElementRequete(@NotBlank @Size(max = 80) String libelle, @NotNull @DecimalMin("1") BigDecimal montant,
                                 boolean imposable, boolean cotisable) {
    }

    public record EmployeRequete(@NotBlank @Size(max = 80) String nom, @Size(max = 80) String prenom,
                                 @Size(max = 30) String telephone, @Size(max = 150) String email,
                                 @Size(max = 80) String fonction, @Size(max = 80) String service,
                                 @NotNull EmployePaie.Contrat typeContrat, LocalDate dateEmbauche, LocalDate dateSortie,
                                 @Size(max = 30) String numeroCnss, @NotNull @DecimalMin("0") BigDecimal salaireBase,
                                 @Min(0) @Max(20) int personnesACharge, boolean soumisCotisations, boolean soumisIrpp,
                                 @NotNull EmployePaie.ModePaiement modePaiement, @Size(max = 60) String coordonneesPaiement,
                                 Long employePresenceId, Long utilisateurId, boolean actif,
                                 @Valid @Size(max = 20) List<ElementRequete> elements) {
    }

    public record ElementReponse(Long id, String libelle, BigDecimal montant, boolean imposable, boolean cotisable) {
    }

    public record EmployeReponse(Long id, String matricule, String nom, String prenom, String nomComplet, String telephone,
                                 String email, String fonction, String service, EmployePaie.Contrat typeContrat,
                                 LocalDate dateEmbauche, LocalDate dateSortie, String numeroCnss, BigDecimal salaireBase,
                                 int personnesACharge, boolean soumisCotisations, boolean soumisIrpp,
                                 EmployePaie.ModePaiement modePaiement, String coordonneesPaiement,
                                 Long employePresenceId, Long utilisateurId, String utilisateurEmail, boolean actif,
                                 List<ElementReponse> elements, BigDecimal brutMensuel) {
    }

    @Transactional(readOnly = true)
    public List<EmployeReponse> lister() {
        Map<Long, String> emails = emailsDesComptes();
        return employes.findAllByOrderByNomAscPrenomAsc().stream().map(e -> reponse(e, emails)).toList();
    }

    public EmployeReponse creer(EmployeRequete r) {
        EmployePaie e = new EmployePaie();
        e.setMatricule(numerotation.prochainNumero("SAL"));
        return enregistrer(e, r);
    }

    public EmployeReponse modifier(Long id, EmployeRequete r) {
        return enregistrer(charger(id), r);
    }

    private EmployeReponse enregistrer(EmployePaie e, EmployeRequete r) {
        if (r.dateSortie() != null && r.dateEmbauche() != null && r.dateSortie().isBefore(r.dateEmbauche())) {
            throw new BusinessException("La date de sortie est avant la date d'embauche");
        }
        if (r.utilisateurId() != null) {
            exigerCompteDeLEntreprise(r.utilisateurId());
            if (employes.existsByUtilisateurIdAndIdNot(r.utilisateurId(), e.getId() == null ? -1L : e.getId())) {
                throw new BusinessException("Ce compte est deja relie a un autre employe");
            }
        }
        if (r.employePresenceId() != null && !r.employePresenceId().equals(e.getEmployePresenceId())) {
            employesPresence.findById(r.employePresenceId())
                    .orElseThrow(() -> new BusinessException("Fiche de presence introuvable"));
            if (employes.existsByEmployePresenceId(r.employePresenceId())) {
                throw new BusinessException("Cette fiche de presence est deja reliee a un autre employe");
            }
        }
        e.setNom(r.nom().trim());
        e.setPrenom(vide(r.prenom()));
        e.setTelephone(vide(r.telephone()));
        e.setEmail(vide(r.email()));
        e.setFonction(vide(r.fonction()));
        e.setService(vide(r.service()));
        e.setTypeContrat(r.typeContrat());
        e.setDateEmbauche(r.dateEmbauche());
        e.setDateSortie(r.dateSortie());
        e.setNumeroCnss(vide(r.numeroCnss()));
        e.setSalaireBase(r.salaireBase());
        e.setPersonnesACharge(r.personnesACharge());
        e.setSoumisCotisations(r.soumisCotisations());
        e.setSoumisIrpp(r.soumisIrpp());
        e.setModePaiement(r.modePaiement());
        e.setCoordonneesPaiement(vide(r.coordonneesPaiement()));
        e.setEmployePresenceId(r.employePresenceId());
        e.setUtilisateurId(r.utilisateurId());
        e.setActif(r.actif());
        e.getElements().clear();
        for (ElementRequete x : r.elements() == null ? List.<ElementRequete>of() : r.elements()) {
            ElementFixe f = new ElementFixe();
            f.setEmploye(e);
            f.setLibelle(x.libelle().trim());
            f.setMontant(x.montant());
            f.setImposable(x.imposable());
            f.setCotisable(x.cotisable());
            e.getElements().add(f);
        }
        return reponse(employes.save(e), emailsDesComptes());
    }

    EmployePaie charger(Long id) {
        return employes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Employe introuvable"));
    }

    /** Fiches de presence pas encore reliees a un employe de la paie. */
    public record FichePresence(Long id, String matricule, String nomComplet, String fonction) {
    }

    @Transactional(readOnly = true)
    public List<FichePresence> fichesPresenceLibres() {
        Set<Long> reliees = employes.findAll().stream().map(EmployePaie::getEmployePresenceId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        return employesPresence.findAllByOrderByNomAscPrenomAsc().stream()
                .filter(p -> p.isActif() && !reliees.contains(p.getId()))
                .map(p -> new FichePresence(p.getId(), p.getMatricule(), p.nomComplet(), p.getFonction())).toList();
    }

    /** Cree un employe de la paie par fiche de presence choisie, sans salaire : a completer ensuite. */
    public List<EmployeReponse> importer(List<Long> idsPresence) {
        Set<Long> libres = fichesPresenceLibres().stream().map(FichePresence::id).collect(Collectors.toSet());
        Map<Long, String> emails = emailsDesComptes();
        return idsPresence.stream().distinct().filter(libres::contains).map(id -> {
            EmployePresence p = employesPresence.findById(id).orElseThrow();
            EmployePaie e = new EmployePaie();
            e.setMatricule(employes.existsByMatricule(p.getMatricule()) ? numerotation.prochainNumero("SAL") : p.getMatricule());
            e.setNom(p.getNom());
            e.setPrenom(p.getPrenom());
            e.setTelephone(p.getTelephone());
            e.setEmail(p.getEmail());
            e.setFonction(p.getFonction());
            e.setService(p.getService());
            e.setDateEmbauche(p.getDateEmbauche());
            e.setEmployePresenceId(p.getId());
            if (p.getUtilisateurId() != null && employes.findByUtilisateurId(p.getUtilisateurId()).isEmpty()) {
                e.setUtilisateurId(p.getUtilisateurId());
            }
            return reponse(employes.save(e), emails);
        }).toList();
    }

    public record Compte(Long id, String nomComplet, String email) {
    }

    /** Comptes de l'entreprise qu'on peut relier a un employe, pour qu'il lise ses bulletins. */
    @Transactional(readOnly = true)
    public List<Compte> comptes() {
        return utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.isActif() && !u.getRoles().contains(Role.SUPER_ADMIN))
                .map(u -> new Compte(u.getId(), u.nomComplet(), u.getEmail())).toList();
    }

    private void exigerCompteDeLEntreprise(Long utilisateurId) {
        utilisateurs.findById(utilisateurId)
                .filter(u -> ContexteEntreprise.exiger().equals(u.getEntrepriseId()))
                .orElseThrow(() -> new BusinessException("Compte utilisateur introuvable"));
    }

    private Map<Long, String> emailsDesComptes() {
        return comptes().stream().collect(Collectors.toMap(Compte::id, Compte::email, (a, b) -> a));
    }

    private EmployeReponse reponse(EmployePaie e, Map<Long, String> emails) {
        BigDecimal brut = e.getSalaireBase().add(e.getElements().stream().map(ElementFixe::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return new EmployeReponse(e.getId(), e.getMatricule(), e.getNom(), e.getPrenom(), e.nomComplet(), e.getTelephone(),
                e.getEmail(), e.getFonction(), e.getService(), e.getTypeContrat(), e.getDateEmbauche(), e.getDateSortie(),
                e.getNumeroCnss(), e.getSalaireBase(), e.getPersonnesACharge(), e.isSoumisCotisations(), e.isSoumisIrpp(),
                e.getModePaiement(), e.getCoordonneesPaiement(), e.getEmployePresenceId(), e.getUtilisateurId(),
                e.getUtilisateurId() == null ? null : emails.get(e.getUtilisateurId()), e.isActif(),
                e.getElements().stream().map(f -> new ElementReponse(f.getId(), f.getLibelle(), f.getMontant(),
                        f.isImposable(), f.isCotisable())).toList(), brut);
    }

    // ------------------------------------------------------------- avances

    public record AvanceRequete(@NotNull Long employeId, @NotNull LocalDate dateAvance, @NotNull @DecimalMin("1") BigDecimal montant,
                                @NotNull @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String moisRetenue,
                                @Size(max = 255) String motif) {
    }

    public record AvanceReponse(Long id, Long employeId, String employe, LocalDate dateAvance, BigDecimal montant,
                                String moisRetenue, String motif, boolean retenue) {
    }

    @Transactional(readOnly = true)
    public List<AvanceReponse> avances() {
        return avances.findAllByOrderByDateAvanceDescIdDesc().stream().map(this::reponse).toList();
    }

    public AvanceReponse creerAvance(AvanceRequete r) {
        EmployePaie e = charger(r.employeId());
        exigerMoisOuvert(e.getId(), r.moisRetenue());
        AvancePaie a = new AvancePaie();
        a.setEmploye(e);
        a.setDateAvance(r.dateAvance());
        a.setMontant(r.montant());
        a.setMoisRetenue(r.moisRetenue());
        a.setMotif(vide(r.motif()));
        AvancePaie enregistree = avances.save(a);
        // Brouillon deja prepare : sans cette ligne, l'avance ne serait jamais retenue.
        brouillon(a).ifPresent(b -> {
            LigneBulletin l = a.ligne();
            l.setBulletin(b);
            l.setOrdre(b.getLignes().stream().filter(x -> x.getOrigine() != LigneBulletin.Origine.CALCUL)
                    .mapToInt(LigneBulletin::getOrdre).max().orElse(0) + 1);
            b.getLignes().add(l);
            recalculer(b);
        });
        return reponse(enregistree);
    }

    public void supprimerAvance(Long id) {
        AvancePaie a = avances.findById(id).orElseThrow(() -> new ResourceNotFoundException("Avance introuvable"));
        exigerMoisOuvert(a.getEmploye().getId(), a.getMoisRetenue());
        brouillon(a).ifPresent(b -> {
            b.getLignes().stream().filter(a::retenuePar)
                    .max(java.util.Comparator.comparing(l -> l.getMontant().compareTo(a.getMontant()) == 0))
                    .ifPresent(b.getLignes()::remove);
            recalculer(b);
        });
        avances.delete(a);
    }

    private java.util.Optional<BulletinPaie> brouillon(AvancePaie a) {
        return bulletins.findByEmployeIdAndMois(a.getEmploye().getId(), a.getMoisRetenue())
                .filter(b -> b.getStatut() == BulletinPaie.Statut.BROUILLON);
    }

    private void recalculer(BulletinPaie b) {
        EmployePaie e = b.getEmploye();
        CalculPaie.calculer(b, e.isSoumisCotisations(), e.isSoumisIrpp(), parametres());
    }

    /** Un bulletin valide ou paye ne bouge plus : ses avances non plus. */
    private void exigerMoisOuvert(Long employeId, String mois) {
        bulletins.findByEmployeIdAndMois(employeId, mois).filter(b -> b.getStatut() != BulletinPaie.Statut.BROUILLON)
                .ifPresent(b -> {
                    throw new BusinessException("Le bulletin de " + mois + " de cet employe est deja valide");
                });
    }

    private AvanceReponse reponse(AvancePaie a) {
        boolean retenue = bulletins.findByEmployeIdAndMois(a.getEmploye().getId(), a.getMoisRetenue())
                .map(b -> b.getStatut() != BulletinPaie.Statut.BROUILLON && b.getLignes().stream().anyMatch(a::retenuePar))
                .orElse(false);
        return new AvanceReponse(a.getId(), a.getEmploye().getId(), a.getEmploye().nomComplet(), a.getDateAvance(),
                a.getMontant(), a.getMoisRetenue(), a.getMotif(), retenue);
    }

    // ------------------------------------------------------------- reglages

    public record CotisationDto(@NotBlank @Size(max = 80) String libelle, @NotNull @DecimalMin("0") BigDecimal tauxSalarie,
                                @NotNull @DecimalMin("0") BigDecimal tauxEmployeur, @DecimalMin("0") BigDecimal plafond) {
    }

    public record TrancheDto(@NotNull @DecimalMin("0") BigDecimal seuil, @NotNull @DecimalMin("0") BigDecimal taux) {
    }

    public record Reglages(@Min(1) @Max(31) int joursParMois, @NotNull @DecimalMin("0.5") BigDecimal heuresParJour,
                           @NotNull @DecimalMin("0") BigDecimal abattementTaux, @DecimalMin("0") BigDecimal abattementPlafond,
                           @NotNull @DecimalMin("0") BigDecimal deductionParCharge, @Min(0) @Max(20) int chargesMax,
                           boolean retenuePresence, @Valid @Size(max = 10) List<CotisationDto> cotisations,
                           @Valid @NotNull @Size(min = 1, max = 20) List<TrancheDto> tranches) {
    }

    /** Reglages de l'entreprise ; a la premiere lecture, ceux du Togo (CNSS et bareme IRPP). */
    public Reglages reglages() {
        ReglagePaie r = reglageCourant();
        return new Reglages(r.getJoursParMois(), r.getHeuresParJour(), r.getAbattementTaux(), r.getAbattementPlafond(),
                r.getDeductionParCharge(), r.getChargesMax(), r.isRetenuePresence(),
                cotisations.findAllByOrderByOrdreAscIdAsc().stream()
                        .map(c -> new CotisationDto(c.getLibelle(), c.getTauxSalarie(), c.getTauxEmployeur(), c.getPlafond())).toList(),
                tranches.findAllByOrderBySeuilAsc().stream().map(t -> new TrancheDto(t.getSeuil(), t.getTaux())).toList());
    }

    public Reglages enregistrer(Reglages d) {
        for (CotisationDto c : d.cotisations()) {
            if (c.tauxSalarie().compareTo(BigDecimal.valueOf(100)) > 0 || c.tauxEmployeur().compareTo(BigDecimal.valueOf(100)) > 0) {
                throw new BusinessException("Un taux de cotisation ne depasse pas 100 %");
            }
        }
        if (d.abattementTaux().compareTo(BigDecimal.valueOf(100)) > 0
                || d.tranches().stream().anyMatch(t -> t.taux().compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw new BusinessException("Un taux ne depasse pas 100 %");
        }
        if (d.tranches().stream().map(t -> t.seuil().stripTrailingZeros()).distinct().count() != d.tranches().size()) {
            throw new BusinessException("Deux tranches de l'IRPP ont le meme seuil");
        }
        ReglagePaie r = reglageCourant();
        r.setJoursParMois(d.joursParMois());
        r.setHeuresParJour(d.heuresParJour());
        r.setAbattementTaux(d.abattementTaux());
        r.setAbattementPlafond(d.abattementPlafond());
        r.setDeductionParCharge(d.deductionParCharge());
        r.setChargesMax(d.chargesMax());
        r.setRetenuePresence(d.retenuePresence());
        cotisations.deleteAll(cotisations.findAll());
        tranches.deleteAll(tranches.findAll());
        cotisations.flush();
        int ordre = 0;
        for (CotisationDto c : d.cotisations()) {
            cotisations.save(cotisation(c.libelle().trim(), c.tauxSalarie(), c.tauxEmployeur(), c.plafond(), ordre++));
        }
        d.tranches().forEach(t -> tranches.save(tranche(t.seuil(), t.taux())));
        return reglages();
    }

    ReglagePaie reglageCourant() {
        return reglages.findFirstByOrderByIdAsc().orElseGet(() -> {
            // Valeurs du Togo a la creation, a verifier par le comptable de l'entreprise.
            cotisations.save(cotisation("CNSS", BigDecimal.valueOf(4), new BigDecimal("17.5"), null, 0));
            long[][] bareme = {{0, 0}, {900_000, 3}, {3_000_000, 10}, {6_000_000, 15}, {9_000_000, 20},
                    {12_000_000, 25}, {15_000_000, 30}, {20_000_000, 35}};
            for (long[] t : bareme) {
                tranches.save(tranche(BigDecimal.valueOf(t[0]), BigDecimal.valueOf(t[1])));
            }
            ReglagePaie r = new ReglagePaie();
            r.setAbattementPlafond(BigDecimal.valueOf(833_333));
            return reglages.save(r);
        });
    }

    /** Parametres du calcul, lus une fois pour tout un mois. */
    CalculPaie.Parametres parametres() {
        ReglagePaie r = reglageCourant();
        return new CalculPaie.Parametres(r.getAbattementTaux(), r.getAbattementPlafond(), r.getDeductionParCharge(),
                r.getChargesMax(),
                cotisations.findAllByOrderByOrdreAscIdAsc().stream().map(c -> new CalculPaie.Cotisation(c.getLibelle(),
                        c.getTauxSalarie(), c.getTauxEmployeur(), c.getPlafond())).toList(),
                tranches.findAllByOrderBySeuilAsc().stream().map(t -> new CalculPaie.Tranche(t.getSeuil(), t.getTaux())).toList());
    }

    private static CotisationPaie cotisation(String libelle, BigDecimal sal, BigDecimal emp, BigDecimal plafond, int ordre) {
        CotisationPaie c = new CotisationPaie();
        c.setLibelle(libelle);
        c.setTauxSalarie(sal);
        c.setTauxEmployeur(emp);
        c.setPlafond(plafond);
        c.setOrdre(ordre);
        return c;
    }

    private static TrancheIrpp tranche(BigDecimal seuil, BigDecimal taux) {
        TrancheIrpp t = new TrancheIrpp();
        t.setSeuil(seuil);
        t.setTaux(taux);
        return t;
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
