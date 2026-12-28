package tg.parcauto.api.pointdevente.apport;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.pointdevente.tresorerie.TresorerieService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Apports de fonds du point de vente, saisis et annules par l'administrateur.
 * L'apport ne touche ni au chiffre d'affaires ni au benefice : il entre a la
 * banque (journal de banque), dans une caisse ouverte (une entree de la
 * session, donc le journal de caisse) ou dans le coffre d'un gerant.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ApportPdvService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");
    private static final long TAILLE_MAX_PIECE = 15L * 1024 * 1024;

    private final ApportPdvRepository repository;
    private final CaisseService caisses;
    private final SessionCaisseRepository sessions;
    private final TresorerieService tresorerie;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final UtilisateurRepository utilisateurs;
    private final StockageFichierService stockage;
    private final tg.parcauto.api.pointdevente.financement.CompteSpecialService comptesSpeciaux;
    private final tg.parcauto.api.pointdevente.financement.AlerteCompteService alertesComptes;

    public record Saisie(
            /** Compte au profil ASSOCIE ; a defaut, {@code apporteurNom} (nom libre). */
            Long associeId,
            @Size(max = 150) String apporteurNom,
            @NotNull @Positive BigDecimal montant,
            /** Date du bordereau ou du virement, pour la banque ; aujourd'hui pour des especes. */
            LocalDate dateApport,
            @NotNull ApportPdv.Mode modeVersement,
            @Size(max = 80) String reference,
            @NotNull ApportPdv.Destination destination,
            Long sessionId,
            Long coffreId,
            @Size(max = 500) String observations,
            /** Compte special des produits finances que l'apport alimente ; nul sinon. */
            Long compteSpecialId) {
    }

    public record Annulation(@NotBlank @Size(max = 500) String motif) {
    }

    public record ApportDto(Long id, String numero, Long associeId, String apporteurNom, BigDecimal montant,
                            LocalDate dateApport, ApportPdv.Mode modeVersement, String modeLibelle, String reference,
                            ApportPdv.Destination destination, String destinationLibelle, String sessionNumero,
                            String caisseNom, String coffreNom, String observations, boolean piece, String pieceNom,
                            ApportPdv.Statut statut, String auteurNom, Instant enregistreLe, Instant annuleLe,
                            String annuleParNom, String motifAnnulation, Long compteSpecialId) {

        static ApportDto de(ApportPdv a) {
            SessionCaisse s = a.getSession();
            return new ApportDto(a.getId(), a.getNumero(), a.getAssocieId(), a.getApporteurNom(), a.getMontant(),
                    a.getDateApport(), a.getModeVersement(), a.getModeVersement().getLibelle(), a.getReference(),
                    a.getDestination(), destinationDe(a), s == null ? null : s.getNumero(),
                    s == null ? null : s.getCaisse().getNom(), a.getCoffreNom(), a.getObservations(),
                    a.getPieceChemin() != null, a.getPieceNom(), a.getStatut(), a.getAuteurNom(), a.getEnregistreLe(),
                    a.getAnnuleLe(), a.getAnnuleParNom(), a.getMotifAnnulation(), a.getCompteSpecialId());
        }

        private static String destinationDe(ApportPdv a) {
            return switch (a.getDestination()) {
                case BANQUE -> "Banque";
                case CAISSE -> a.getSession() == null ? "Caisse" : "Caisse " + a.getSession().getCaisse().getNom();
                case COFFRE -> "Coffre de " + a.getCoffreNom();
            };
        }
    }

    /** Cumul d'un apporteur et sa part dans le total des apports valides. */
    public record Apporteur(Long associeId, String nom, BigDecimal total, long nombre, BigDecimal part) {
    }

    public record Synthese(BigDecimal total, BigDecimal banque, BigDecimal caisse, BigDecimal coffre,
                           List<Apporteur> apporteurs, List<ApportDto> apports) {
    }

    public record Choix(Long id, String libelle) {
    }

    /** Compte special propose a un associe qui le finance. */
    public record CompteChoix(Long id, String libelle, List<Long> associes) {
    }

    /**
     * Ce que le formulaire propose : associes, sessions ouvertes, coffres (circuit des especes actif)
     * et comptes speciaux des produits finances (option associes), avec leurs financeurs.
     */
    public record Formulaire(List<Choix> associes, List<Choix> sessions, List<Choix> coffres, boolean circuitActif,
                             List<CompteChoix> comptesSpeciaux) {
    }

    @Transactional(readOnly = true)
    public Synthese synthese(LocalDate du, LocalDate au) {
        List<ApportPdv> periode = repository.periode(du, au);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal banque = BigDecimal.ZERO;
        BigDecimal caisse = BigDecimal.ZERO;
        BigDecimal coffre = BigDecimal.ZERO;
        Map<String, BigDecimal[]> parApporteur = new LinkedHashMap<>();
        Map<String, Long> ids = new LinkedHashMap<>();
        for (ApportPdv a : periode) {
            if (a.getStatut() != ApportPdv.Statut.VALIDE) {
                continue;
            }
            total = total.add(a.getMontant());
            switch (a.getDestination()) {
                case BANQUE -> banque = banque.add(a.getMontant());
                case CAISSE -> caisse = caisse.add(a.getMontant());
                case COFFRE -> coffre = coffre.add(a.getMontant());
            }
            String cle = a.getAssocieId() != null ? "#" + a.getAssocieId() : a.getApporteurNom().trim().toLowerCase(Locale.ROOT);
            BigDecimal[] cumul = parApporteur.computeIfAbsent(cle, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            cumul[0] = cumul[0].add(a.getMontant());
            cumul[1] = cumul[1].add(BigDecimal.ONE);
            ids.putIfAbsent(cle, a.getAssocieId());
        }
        List<Apporteur> apporteurs = new ArrayList<>();
        Map<String, String> noms = new LinkedHashMap<>();
        for (ApportPdv a : periode) {
            String cle = a.getAssocieId() != null ? "#" + a.getAssocieId() : a.getApporteurNom().trim().toLowerCase(Locale.ROOT);
            noms.putIfAbsent(cle, a.getApporteurNom());
        }
        for (var e : parApporteur.entrySet()) {
            BigDecimal part = total.signum() == 0 ? BigDecimal.ZERO
                    : e.getValue()[0].multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
            apporteurs.add(new Apporteur(ids.get(e.getKey()), noms.get(e.getKey()), e.getValue()[0],
                    e.getValue()[1].longValue(), part));
        }
        apporteurs.sort(Comparator.comparing(Apporteur::total).reversed());
        return new Synthese(total, banque, caisse, coffre, apporteurs, periode.stream().map(ApportDto::de).toList());
    }

    @Transactional(readOnly = true)
    public Formulaire choix() {
        List<Choix> associes = comptesAssocies().stream().map(u -> new Choix(u.getId(), u.nomComplet())).toList();
        List<Choix> ouvertes = sessions.findByStatut(SessionCaisse.Statut.OUVERTE).stream()
                .sorted(Comparator.comparing(SessionCaisse::getOuverteLe).reversed())
                .map(s -> new Choix(s.getId(), s.getCaisse().getNom() + " - " + s.getNumero()))
                .toList();
        boolean circuit = reglages.lire().circuitCaisseActif();
        List<Choix> coffres = circuit
                ? tresorerie.coffres().stream().map(c -> new Choix(c.gerantId(), c.gerantNom())).toList()
                : List.of();
        List<CompteChoix> comptes = new ArrayList<>();
        if (reglages.lire().associesActif()) {
            Map<Long, CompteChoix> parCompte = new LinkedHashMap<>();
            for (Choix associe : associes) {
                for (var c : comptesSpeciaux.comptesFinancesPar(associe.id())) {
                    parCompte.computeIfAbsent(c.id(), k -> new CompteChoix(c.id(), c.libelle(), new ArrayList<>()))
                            .associes().add(associe.id());
                }
            }
            comptes.addAll(parCompte.values());
        }
        return new Formulaire(associes, ouvertes, coffres, circuit, comptes);
    }

    public ApportDto enregistrer(Saisie saisie, UtilisateurPrincipal admin) {
        ApportPdv a = new ApportPdv();
        if (saisie.associeId() != null) {
            Utilisateur associe = comptesAssocies().stream().filter(u -> u.getId().equals(saisie.associeId())).findFirst()
                    .orElseThrow(() -> ResourceNotFoundException.of("Associe", saisie.associeId()));
            a.setAssocieId(associe.getId());
            a.setApporteurNom(associe.nomComplet());
        } else if (saisie.apporteurNom() != null && !saisie.apporteurNom().isBlank()) {
            a.setApporteurNom(saisie.apporteurNom().trim());
        } else {
            throw new BusinessException("Choisissez l'associe qui apporte, ou saisissez le nom de l'apporteur");
        }
        if (saisie.compteSpecialId() != null) {
            reglages.exigerAssocies();
            comptesSpeciaux.exigerFinanceur(saisie.compteSpecialId(), a.getAssocieId());
            a.setCompteSpecialId(saisie.compteSpecialId());
            alertesComptes.oublierAlertes();
        }
        BigDecimal montant = saisie.montant().setScale(2, RoundingMode.HALF_UP);
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        LocalDate date = saisie.dateApport() == null ? aujourdhui : saisie.dateApport();
        if (date.isAfter(aujourdhui)) {
            throw new BusinessException("La date de l'apport ne peut pas etre dans le futur");
        }
        a.setNumero(numerotation.prochainNumero("APP"));
        a.setMontant(montant);
        a.setModeVersement(saisie.modeVersement());
        a.setReference(vide(saisie.reference()));
        a.setDestination(saisie.destination());
        a.setObservations(vide(saisie.observations()));
        a.setAuteurNom(admin.getNomComplet());
        a.setEnregistreLe(Instant.now());
        switch (saisie.destination()) {
            case BANQUE -> a.setDateApport(date);
            case CAISSE -> {
                especes(saisie, "une caisse");
                if (saisie.sessionId() == null) {
                    throw new BusinessException("Choisissez la caisse ouverte qui recoit les especes");
                }
                // Des especes entrent maintenant dans le tiroir : l'apport est date du jour.
                a.setDateApport(aujourdhui);
                a.setSession(caisses.sessionOuverte(saisie.sessionId()));
            }
            case COFFRE -> {
                especes(saisie, "un coffre");
                if (!reglages.lire().circuitCaisseActif()) {
                    throw new BusinessException("Le coffre du gerant n'existe qu'avec le circuit des especes, active dans les reglages");
                }
                var coffre = tresorerie.coffres().stream().filter(c -> c.gerantId().equals(saisie.coffreId())).findFirst()
                        .orElseThrow(() -> new BusinessException("Choisissez le gerant dont le coffre recoit les especes"));
                a.setDateApport(aujourdhui);
                a.setCoffreId(coffre.gerantId());
                a.setCoffreNom(coffre.gerantNom());
            }
        }
        repository.save(a);
        if (a.getDestination() == ApportPdv.Destination.CAISSE) {
            a.setMouvementCaisseId(caisses.entreeApport(a.getSession().getId(), montant,
                    a.libelle() + " - " + a.getNumero(), admin).getId());
        }
        return ApportDto.de(a);
    }

    /**
     * Annulation par l'administrateur, tracee. L'argent doit encore etre la : une caisse
     * ouverte qui contient ces especes, un coffre dont le solde les couvre.
     */
    public ApportDto annuler(Long id, String motif, UtilisateurPrincipal admin) {
        ApportPdv a = charger(id);
        if (a.getStatut() == ApportPdv.Statut.ANNULE) {
            throw new BusinessException("L'apport " + a.getNumero() + " est deja annule");
        }
        if (a.getCompteSpecialId() != null) {
            comptesSpeciaux.exigerAnnulationApport(a.getCompteSpecialId(), a.getAssocieId(), a.getMontant());
            alertesComptes.oublierAlertes();
        }
        switch (a.getDestination()) {
            case CAISSE -> {
                if (a.getMouvementCaisseId() != null) {
                    caisses.retirerEntreeApport(a.getMouvementCaisseId(), "l'apport " + a.getNumero());
                    a.setMouvementCaisseId(null);
                }
            }
            case COFFRE -> {
                BigDecimal solde = tresorerie.solde(a.getCoffreId());
                if (solde.compareTo(a.getMontant()) < 0) {
                    throw new BusinessException("Annulation impossible : le coffre de " + a.getCoffreNom()
                            + " ne contient plus que " + entier(solde.max(BigDecimal.ZERO)) + " F");
                }
            }
            case BANQUE -> {
                // Le compte de l'entreprise suit ses ecritures : l'apport en sort simplement.
            }
        }
        a.setStatut(ApportPdv.Statut.ANNULE);
        a.setAnnuleLe(Instant.now());
        a.setAnnuleParNom(admin.getNomComplet());
        a.setMotifAnnulation(motif.trim());
        return ApportDto.de(a);
    }

    /** Bordereau, avis de virement ou recu, joint a tout moment par l'administrateur. */
    public ApportDto joindrePiece(Long id, MultipartFile fichier) {
        ApportPdv a = charger(id);
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Fichier vide");
        }
        if (fichier.getSize() > TAILLE_MAX_PIECE) {
            throw new BusinessException("La piece depasse 15 Mo");
        }
        String ancien = a.getPieceChemin();
        a.setPieceChemin(stockage.enregistrer(fichier, "pdv-apports/" + a.getId()));
        a.setPieceNom(fichier.getOriginalFilename() == null ? "piece" : fichier.getOriginalFilename());
        a.setPieceType(fichier.getContentType());
        stockage.supprimer(ancien);
        return ApportDto.de(a);
    }

    @Transactional(readOnly = true)
    public ApportPdv avecPiece(Long id) {
        ApportPdv a = charger(id);
        if (a.getPieceChemin() == null) {
            throw new ResourceNotFoundException("Aucune piece jointe a l'apport " + a.getNumero());
        }
        return a;
    }

    @Transactional(readOnly = true)
    public org.springframework.core.io.Resource piece(ApportPdv a) {
        return stockage.charger(a.getPieceChemin());
    }

    private ApportPdv charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Apport", id));
    }

    private List<Utilisateur> comptesAssocies() {
        return utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.getRoles().contains(Role.ASSOCIE))
                .toList();
    }

    private static void especes(Saisie saisie, String ou) {
        if (saisie.modeVersement() != ApportPdv.Mode.ESPECES) {
            throw new BusinessException("Seules des especes peuvent etre versees dans " + ou);
        }
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue()).replace(' ', ' ');
    }
}
