package tg.parcauto.api.agence.fonds;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.cloture.VerrouJournee;
import tg.parcauto.api.agence.pilotage.RapportAgenceService;
import tg.parcauto.api.agence.tresorerie.CompteAgence;
import tg.parcauto.api.agence.tresorerie.CompteAgenceRepository;
import tg.parcauto.api.agence.tresorerie.Ecriture;
import tg.parcauto.api.agence.tresorerie.JourneeCaisse;
import tg.parcauto.api.agence.tresorerie.NatureEcriture;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.agence.tresorerie.TypeCompte;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fonds de roulement et apports de capitaux des agences.
 * <p>
 * Chaque produit (float d'un service, recharge, especes, banque) peut recevoir
 * un fond alloue : ce dont il a besoin pour tourner. Leur somme est le besoin
 * en fonds de roulement de l'agence, compare aux soldes reels.
 * <p>
 * Les apports se font a une agence, saisis par l'administrateur : un apporteur
 * fait entrer de l'argent neuf, le benefice reinvesti deplace un montant choisi
 * d'un compte de l'agence (les commissions en general) vers le compte qui en a
 * besoin. La part de chaque apporteur se calcule sur ce qui a ete reellement
 * verse ; aucun apport n'est remboursable pour le moment.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FondsService {

    /** Comptes qui peuvent recevoir un fond alloue ; les especes regroupent la caisse generale et les caisses des caissiers. */
    private static final Set<TypeCompte> PRODUITS = EnumSet.of(TypeCompte.CAISSE_GENERALE, TypeCompte.FLOAT, TypeCompte.RECHARGE,
            TypeCompte.BANQUE, TypeCompte.FONDS_EXPLOITATION);

    private final ApporteurRepository apporteurs;
    private final ApportAgenceRepository apports;
    private final CompteAgenceRepository comptes;
    private final PerimetreAgence perimetre;
    private final RegistreService registre;
    private final VerrouJournee verrou;
    private final NumerotationService numerotation;
    private final AuditAgenceService audit;
    private final RapportAgenceService rapports;

    // ------------------------------------------------------------------ requetes et vues

    public record ApporteurRequete(@NotBlank @Size(max = 150) String nom, @Size(max = 30) String telephone,
                                   @Size(max = 500) String observations, Boolean actif) {
    }

    public record ApporteurDto(Long id, String nom, String telephone, String observations, boolean actif, long totalApporte) {
    }

    public record FondRequete(@PositiveOrZero Long fondAlloue) {
    }

    public record ApportRequete(@NotNull Long agenceId, @NotNull ApportAgence.Source source, Long apporteurId,
                                @NotNull @Positive Long montant, LocalDate dateApport, @NotNull Long compteId, Long compteSourceId,
                                @Size(max = 500) String observations) {
    }

    public record ApportDto(Long id, String numero, Long agenceId, String agenceNom, ApportAgence.Source source, String sourceLibelle,
                            Long apporteurId, String apporteurNom, long montant, LocalDate dateApport, Long compteId, String compteNom,
                            Long compteSourceId, String compteSourceNom, String observations, ApportAgence.Statut statut,
                            String auteurNom, Instant annuleLe, String annuleParNom, String motifAnnulation) {
    }

    /** Un produit de l'agence : son fond alloue, son solde reel et l'ecart (negatif : il manque de l'argent). */
    public record LigneFonds(Long compteId, String libelle, TypeCompte type, Long fondAlloue, long solde, Long ecart) {
    }

    /** Besoin : somme des fonds alloues ; disponible : soldes de ces memes produits ; a injecter : somme des manques. */
    public record AgenceFonds(Long agenceId, String agenceNom, List<LigneFonds> lignes, long besoin, long disponible,
                              long aInjecter, long totalApporte) {
    }

    /** Ce qu'une source a reellement verse et sa part du total ; apporteurId vide pour le benefice reinvesti. */
    public record PartApport(Long apporteurId, String nom, ApportAgence.Source source, long montant, double part) {
    }

    public record Synthese(List<AgenceFonds> agences, long besoin, long disponible, long aInjecter, List<PartApport> parts,
                           long totalApports, long resultatMois, long reinvestiMois) {
    }

    // ------------------------------------------------------------------ fonds de roulement

    @Transactional(readOnly = true)
    public Synthese synthese(Long agenceId) {
        List<Agence> agences = agences(agenceId);
        Set<Long> ids = agences.stream().map(Agence::getId).collect(Collectors.toSet());
        Map<Long, List<CompteAgence>> parAgence = ids.isEmpty() ? Map.of()
                : comptes.findByAgenceIdIn(ids).stream().collect(Collectors.groupingBy(CompteAgence::getAgenceId));
        List<ApportAgence> valides = valides(ids);
        Map<Long, Long> apporteParAgence = valides.stream()
                .collect(Collectors.groupingBy(ApportAgence::getAgenceId, Collectors.summingLong(ApportAgence::getMontant)));

        List<AgenceFonds> blocs = new ArrayList<>();
        for (Agence agence : agences) {
            List<CompteAgence> liste = parAgence.getOrDefault(agence.getId(), List.of());
            long especesCaissiers = liste.stream().filter(c -> c.getType() == TypeCompte.CAISSE_CAISSIER)
                    .mapToLong(CompteAgence::getSolde).sum();
            List<LigneFonds> lignes = liste.stream()
                    .filter(c -> PRODUITS.contains(c.getType()) && (c.isActif() || c.getFondAlloue() != null))
                    .sorted(Comparator.comparingInt((CompteAgence c) -> ordre(c.getType())).thenComparing(CompteAgence::getLibelle))
                    .map(c -> {
                        long solde = c.getSolde() + (c.getType() == TypeCompte.CAISSE_GENERALE ? especesCaissiers : 0);
                        String libelle = c.getType() == TypeCompte.CAISSE_GENERALE ? "Espèces (caisse générale et caisses)" : c.getLibelle();
                        return new LigneFonds(c.getId(), libelle, c.getType(), c.getFondAlloue(), solde,
                                c.getFondAlloue() == null ? null : solde - c.getFondAlloue());
                    })
                    .toList();
            long besoin = lignes.stream().filter(l -> l.fondAlloue() != null).mapToLong(LigneFonds::fondAlloue).sum();
            long disponible = lignes.stream().filter(l -> l.fondAlloue() != null).mapToLong(LigneFonds::solde).sum();
            long aInjecter = lignes.stream().filter(l -> l.ecart() != null && l.ecart() < 0).mapToLong(l -> -l.ecart()).sum();
            blocs.add(new AgenceFonds(agence.getId(), agence.getNom(), lignes, besoin, disponible, aInjecter,
                    apporteParAgence.getOrDefault(agence.getId(), 0L)));
        }

        long total = valides.stream().mapToLong(ApportAgence::getMontant).sum();
        Map<Long, String> noms = apporteurs.findAll().stream().collect(Collectors.toMap(Apporteur::getId, Apporteur::getNom));
        Map<Long, Long> parApporteur = new LinkedHashMap<>();
        long benefice = 0;
        for (ApportAgence a : valides) {
            if (a.getSource() == ApportAgence.Source.BENEFICE) {
                benefice += a.getMontant();
            } else {
                parApporteur.merge(a.getApporteurId(), a.getMontant(), Long::sum);
            }
        }
        List<PartApport> parts = new ArrayList<>();
        parApporteur.forEach((id, montant) -> parts.add(new PartApport(id, noms.getOrDefault(id, "?"), ApportAgence.Source.APPORTEUR,
                montant, part(montant, total))));
        parts.sort(Comparator.comparingLong(PartApport::montant).reversed());
        if (benefice > 0) {
            parts.add(new PartApport(null, ApportAgence.Source.BENEFICE.getLibelle(), ApportAgence.Source.BENEFICE, benefice, part(benefice, total)));
        }

        LocalDate aujourdhui = LocalDate.now(JourneeCaisse.FUSEAU);
        LocalDate debutMois = aujourdhui.withDayOfMonth(1);
        long reinvestiMois = valides.stream().filter(a -> a.getSource() == ApportAgence.Source.BENEFICE && !a.getDateApport().isBefore(debutMois))
                .mapToLong(ApportAgence::getMontant).sum();
        return new Synthese(blocs, blocs.stream().mapToLong(AgenceFonds::besoin).sum(), blocs.stream().mapToLong(AgenceFonds::disponible).sum(),
                blocs.stream().mapToLong(AgenceFonds::aInjecter).sum(), parts, total, rapports.resultatNet(ids, debutMois, aujourdhui), reinvestiMois);
    }

    /** Fixe (ou retire, avec une valeur vide) le fond alloue d'un produit de l'agence. */
    public LigneFonds fixerFond(Long compteId, FondRequete r) {
        CompteAgence c = comptes.findById(compteId).orElseThrow(() -> ResourceNotFoundException.of("Compte", compteId));
        Agence agence = perimetre.exiger(c.getAgenceId());
        if (!PRODUITS.contains(c.getType())) {
            throw new BusinessException("Le compte " + c.getLibelle() + " ne reçoit pas de fond alloué");
        }
        Long avant = c.getFondAlloue();
        c.setFondAlloue(r.fondAlloue());
        audit.tracer(agence.getId(), "MODIFICATION", "FOND_ALLOUE", c.getId(), "Fond alloué de " + c.getLibelle() + " : "
                + (avant == null ? "aucun" : RegistreService.francs(avant)) + " -> "
                + (r.fondAlloue() == null ? "aucun" : RegistreService.francs(r.fondAlloue())), avant, r.fondAlloue());
        return synthese(agence.getId()).agences().get(0).lignes().stream()
                .filter(l -> l.compteId().equals(c.getId())).findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Compte", compteId));
    }

    // ------------------------------------------------------------------ apporteurs

    @Transactional(readOnly = true)
    public List<ApporteurDto> apporteurs() {
        Map<Long, Long> totaux = valides(perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet())).stream()
                .filter(a -> a.getApporteurId() != null)
                .collect(Collectors.groupingBy(ApportAgence::getApporteurId, Collectors.summingLong(ApportAgence::getMontant)));
        return apporteurs.findAllByOrderByNomAsc().stream().map(a -> versDto(a, totaux.getOrDefault(a.getId(), 0L))).toList();
    }

    public ApporteurDto creerApporteur(ApporteurRequete r) {
        String nom = r.nom().trim();
        if (apporteurs.existsByNomIgnoreCase(nom)) {
            throw new BusinessException("Un apporteur s'appelle déjà " + nom);
        }
        Apporteur a = new Apporteur();
        appliquer(a, r);
        a = apporteurs.save(a);
        audit.tracer(null, "CREATION", "APPORTEUR", a.getId(), "Apporteur " + a.getNom() + " ajouté", null, r);
        return versDto(a, 0);
    }

    public ApporteurDto modifierApporteur(Long id, ApporteurRequete r) {
        Apporteur a = apporteurs.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Apporteur", id));
        String nom = r.nom().trim();
        if (apporteurs.existsByNomIgnoreCaseAndIdNot(nom, id)) {
            throw new BusinessException("Un apporteur s'appelle déjà " + nom);
        }
        String avant = a.getNom();
        appliquer(a, r);
        audit.tracer(null, "MODIFICATION", "APPORTEUR", a.getId(), "Apporteur " + avant + " modifié", avant, r);
        long total = valides(perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet())).stream()
                .filter(x -> id.equals(x.getApporteurId())).mapToLong(ApportAgence::getMontant).sum();
        return versDto(a, total);
    }

    /** Supprime un apporteur sans apport ; un apporteur qui a deja verse se desactive seulement. */
    public void supprimerApporteur(Long id) {
        Apporteur a = apporteurs.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Apporteur", id));
        if (apports.existsByApporteurId(id)) {
            throw new BusinessException(a.getNom() + " a déjà des apports : désactivez-le plutôt que de le supprimer");
        }
        apporteurs.delete(a);
        audit.tracer(null, "SUPPRESSION", "APPORTEUR", id, "Apporteur " + a.getNom() + " supprimé", a.getNom(), null);
    }

    // ------------------------------------------------------------------ apports

    @Transactional(readOnly = true)
    public List<ApportDto> apports(Long agenceId) {
        Set<Long> ids = agences(agenceId).stream().map(Agence::getId).collect(Collectors.toSet());
        Contexte ctx = contexte();
        return ids.isEmpty() ? List.of() : apports.findByAgenceIdInOrderByDateApportDescIdDesc(ids).stream().map(a -> versDto(a, ctx)).toList();
    }

    public ApportDto enregistrer(ApportRequete r, UtilisateurPrincipal auteur) {
        Agence agence = perimetre.exiger(r.agenceId());
        CompteAgence compte = compte(agence, r.compteId());
        LocalDate aujourdhui = LocalDate.now(JourneeCaisse.FUSEAU);
        LocalDate date = r.dateApport() != null ? r.dateApport() : aujourdhui;
        if (date.isAfter(aujourdhui)) {
            throw new BusinessException("La date de l'apport ne peut pas être dans le futur");
        }
        ApportAgence a = new ApportAgence();
        a.setAgenceId(agence.getId());
        a.setNumero(numerotation.prochainNumero("APP"));
        a.setSource(r.source());
        a.setMontant(r.montant());
        a.setDateApport(date);
        a.setJournee(registre.journee(Instant.now()));
        a.setCompteId(compte.getId());
        a.setObservations(texte(r.observations()));
        a.setAuteurNom(auteur.getNomComplet());

        List<RegistreService.Mouvement> mouvements = new ArrayList<>();
        mouvements.add(RegistreService.Mouvement.de(compte.getId(), r.montant()));
        String origine;
        if (r.source() == ApportAgence.Source.APPORTEUR) {
            if (r.apporteurId() == null) {
                throw new BusinessException("Choisissez l'apporteur");
            }
            Apporteur apporteur = apporteurs.findById(r.apporteurId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Apporteur", r.apporteurId()));
            if (!apporteur.isActif()) {
                throw new BusinessException("L'apporteur " + apporteur.getNom() + " est désactivé");
            }
            a.setApporteurId(apporteur.getId());
            origine = apporteur.getNom();
        } else {
            if (r.compteSourceId() == null) {
                throw new BusinessException("Choisissez le compte d'ou sort le bénéfice réinvesti");
            }
            CompteAgence source = compte(agence, r.compteSourceId());
            if (source.getId().equals(compte.getId())) {
                throw new BusinessException("Le compte qui reçoit doit être différent du compte d'ou sort le bénéfice");
            }
            a.setCompteSourceId(source.getId());
            mouvements.add(RegistreService.Mouvement.de(source.getId(), -r.montant()));
            origine = "bénéfice pris sur " + source.getLibelle();
        }
        ApportAgence enregistre = apports.save(a);
        Ecriture e = registre.enregistrer(new RegistreService.Entete(agence.getId(), NatureEcriture.APPORT,
                enregistre.getNumero() + " - " + r.source().getLibelle() + " (" + origine + ") vers " + compte.getLibelle(),
                enregistre.getObservations(), "APPORT", enregistre.getId()), mouvements);
        enregistre.setEcritureId(e.getId());
        audit.tracer(agence.getId(), "CREATION", "APPORT", enregistre.getId(), r.source().getLibelle() + " " + enregistre.getNumero()
                + " de " + RegistreService.francs(r.montant()) + " (" + origine + ") vers " + compte.getLibelle(), null, r);
        return versDto(enregistre, contexte());
    }

    /** Annule un apport par l'ecriture inverse, tant que sa journee n'est pas cloturee. */
    public ApportDto annuler(Long id, String motif, UtilisateurPrincipal auteur) {
        ApportAgence a = apports.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Apport", id));
        perimetre.exiger(a.getAgenceId());
        if (a.getStatut() != ApportAgence.Statut.VALIDE) {
            throw new BusinessException("L'apport " + a.getNumero() + " est déjà annulé");
        }
        if (motif == null || motif.isBlank()) {
            throw new BusinessException("Le motif de l'annulation est obligatoire");
        }
        verrou.exigerOuverte(a.getAgenceId(), a.getJournee(), "l'annulation de cet apport");
        Ecriture inverse = registre.contrePasser(a.getEcritureId(), motif.trim());
        a.setStatut(ApportAgence.Statut.ANNULE);
        a.setAnnulationEcritureId(inverse.getId());
        a.setAnnuleLe(Instant.now());
        a.setAnnuleParNom(auteur.getNomComplet());
        a.setMotifAnnulation(motif.trim());
        audit.tracer(a.getAgenceId(), "ANNULATION", "APPORT", a.getId(), "Apport " + a.getNumero() + " de "
                + RegistreService.francs(a.getMontant()) + " annulé (" + motif.trim() + ")", "VALIDE", "ANNULE");
        return versDto(a, contexte());
    }

    // ------------------------------------------------------------------ outils

    private List<Agence> agences(Long agenceId) {
        return agenceId != null ? List.of(perimetre.exiger(agenceId)) : perimetre.visibles();
    }

    private List<ApportAgence> valides(Set<Long> agences) {
        return agences.isEmpty() ? List.of() : apports.findByAgenceIdInOrderByDateApportDescIdDesc(agences).stream()
                .filter(a -> a.getStatut() == ApportAgence.Statut.VALIDE).toList();
    }

    private CompteAgence compte(Agence agence, Long id) {
        CompteAgence c = comptes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Compte", id));
        if (!c.getAgenceId().equals(agence.getId())) {
            throw new BusinessException("Le compte " + c.getLibelle() + " n'appartient pas à l'agence " + agence.getNom());
        }
        if (!c.isActif()) {
            throw new BusinessException("Le compte " + c.getLibelle() + " est désactivé");
        }
        return c;
    }

    private static int ordre(TypeCompte type) {
        return switch (type) {
            case CAISSE_GENERALE -> 0;
            case FLOAT -> 1;
            case RECHARGE -> 2;
            case BANQUE -> 3;
            default -> 4;
        };
    }

    private static double part(long montant, long total) {
        return total == 0 ? 0 : Math.round(montant * 1000.0 / total) / 10.0;
    }

    private static void appliquer(Apporteur a, ApporteurRequete r) {
        a.setNom(r.nom().trim());
        a.setTelephone(texte(r.telephone()));
        a.setObservations(texte(r.observations()));
        if (r.actif() != null) {
            a.setActif(r.actif());
        }
    }

    private static String texte(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ApporteurDto versDto(Apporteur a, long total) {
        return new ApporteurDto(a.getId(), a.getNom(), a.getTelephone(), a.getObservations(), a.isActif(), total);
    }

    private record Contexte(Map<Long, String> agences, Map<Long, String> comptes, Map<Long, String> apporteurs) {
    }

    private Contexte contexte() {
        List<Agence> visibles = perimetre.visibles();
        return new Contexte(visibles.stream().collect(Collectors.toMap(Agence::getId, Agence::getNom)),
                comptes.findByAgenceIdIn(visibles.stream().map(Agence::getId).toList()).stream()
                        .collect(Collectors.toMap(CompteAgence::getId, CompteAgence::getLibelle)),
                apporteurs.findAll().stream().collect(Collectors.toMap(Apporteur::getId, Apporteur::getNom, (x, y) -> x)));
    }

    private static ApportDto versDto(ApportAgence a, Contexte ctx) {
        return new ApportDto(a.getId(), a.getNumero(), a.getAgenceId(), ctx.agences().get(a.getAgenceId()), a.getSource(),
                a.getSource().getLibelle(), a.getApporteurId(), a.getApporteurId() == null ? null : ctx.apporteurs().get(a.getApporteurId()),
                a.getMontant(), a.getDateApport(), a.getCompteId(), ctx.comptes().get(a.getCompteId()), a.getCompteSourceId(),
                a.getCompteSourceId() == null ? null : ctx.comptes().get(a.getCompteSourceId()), a.getObservations(), a.getStatut(),
                a.getAuteurNom(), a.getAnnuleLe(), a.getAnnuleParNom(), a.getMotifAnnulation());
    }
}
