package tg.parcauto.api.examen.concours;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.abonnement.LimiteFormuleService;
import tg.parcauto.api.plateforme.abonnement.Ressource;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.presence.SecuritePresence;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Concours ouverts au public. Le candidat s'inscrit sans compte ; si le concours
 * est payant, il regle les frais par mobile money (PayGate) ; une fois regle, il
 * recoit une fiche eleve sans classe et compose depuis l'espace eleve.
 * <p>
 * Le candidat suit son inscription grace a un jeton (lien envoye par WhatsApp a
 * l'inscription) ; seule l'empreinte du jeton est gardee. Le mot de passe
 * provisoire est tire et montre une seule fois, a la premiere visite apres le
 * paiement : il n'est jamais stocke en clair.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ConcoursService {

    /**
     * Une inscription en attente de paiement garde sa place (et son numero) jusqu'a ce que
     * PayGate la dise expiree ou refusee : un paiement confirme ne depasse donc jamais les places.
     */
    private static final java.util.Set<StatutInscription> TIENNENT_UNE_PLACE =
            java.util.EnumSet.of(StatutInscription.EN_ATTENTE, StatutInscription.PAYEE);

    private static final String ALPHABET_MOT_DE_PASSE = "abcdefghjkmnpqrstuvwxyz23456789";

    private final ExamenRepository examens;
    private final ExamenService fichesExamen;
    private final InscriptionRepository inscriptions;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final PasswordEncoder encodeur;
    private final LimiteFormuleService limites;
    private final NotificationService notifications;
    private final PayGateClient payGate;
    private final SecureRandom hasard = new SecureRandom();

    @Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    // ================================================================ vues et requetes

    public record ConcoursPublic(Long id, String titre, String matiere, String consignes, Instant debut, Instant fin,
                                 int dureeMinutes, BigDecimal frais, Integer placesRestantes, boolean paiementEnLigne,
                                 boolean inscriptionOuverte, String etablissement) {
    }

    public record Demande(@NotBlank @Size(max = 80) String nom, @Size(max = 80) String prenom, LocalDate dateNaissance,
                          @NotBlank @Size(max = 30) String telephone, @Email @Size(max = 150) String email,
                          @Size(max = 10) String reseau, @Size(max = 20) String telephonePaiement) {
    }

    /** Ce que voit le candidat : etat de son inscription, et ses identifiants une seule fois. */
    public record Suivi(String jeton, String statut, String concours, BigDecimal montant, String message,
                        String codeEtablissement, String matricule, String motDePasse, Instant debut, Instant fin) {
    }

    public record InscriptionVue(Long id, String candidat, String telephone, String email, String statut,
                                 BigDecimal montant, String reseau, Instant creeLe, Instant payeeLe, String matricule,
                                 String referencePaiement) {
    }

    public record ListeInscriptions(long payees, long enAttente, BigDecimal encaisse, List<InscriptionVue> inscriptions) {
    }

    /** Inscription preparee, avant la demande de paiement (faite hors transaction). */
    record Preparee(Long id, String jeton, String identifiant, long montant, String telephonePaiement, String reseau,
                    String description, boolean gratuite) {
    }

    // ================================================================ cote public

    @Transactional(readOnly = true)
    public List<ConcoursPublic> ouverts(Long etablissementId) {
        Etablissement etab = structure.etablissement(etablissementId);
        Instant maintenant = Instant.now();
        return examens.findByStatutAndEtablissementId(StatutExamen.PUBLIE, etablissementId).stream()
                .filter(Examen::isInscriptionPublique)
                .filter(x -> x.getFin().isAfter(maintenant))
                .sorted(java.util.Comparator.comparing(Examen::getDebut))
                .map(x -> vue(x, etab)).toList();
    }

    @Transactional(readOnly = true)
    public ConcoursPublic detail(Long etablissementId, Long examenId) {
        return vue(concours(etablissementId, examenId), structure.etablissement(etablissementId));
    }

    private ConcoursPublic vue(Examen x, Etablissement etab) {
        Integer restantes = x.getPlacesMax() == null ? null
                : (int) Math.max(0, x.getPlacesMax() - inscriptions.countByExamenIdAndStatutIn(x.getId(), TIENNENT_UNE_PLACE));
        return new ConcoursPublic(x.getId(), x.getTitre(), structure.matiere(x.getMatiereId()).getNom(), x.getConsignes(),
                x.getDebut(), x.getFin(), x.getDureeMinutes(), x.getFraisInscription(), restantes, payGate.actif(),
                ouvert(x) && (restantes == null || restantes > 0), etab.getNom());
    }

    private static boolean ouvert(Examen x) {
        return x.isInscriptionPublique() && x.getStatut() == StatutExamen.PUBLIE && x.getFin().isAfter(Instant.now());
    }

    private Examen concours(Long etablissementId, Long examenId) {
        Examen x = examens.findById(examenId).orElseThrow(() -> new ResourceNotFoundException("Concours introuvable"));
        if (!x.getEtablissementId().equals(etablissementId) || !x.isInscriptionPublique()
                || x.getStatut() == StatutExamen.BROUILLON) {
            throw new ResourceNotFoundException("Concours introuvable");
        }
        return x;
    }

    /** Enregistre l'inscription ; un concours gratuit est regle tout de suite. */
    Preparee preparer(Long etablissementId, Long examenId, Demande d) {
        concours(etablissementId, examenId);
        // Deux inscriptions simultanees passent l'une apres l'autre : places et numeros restent justes.
        Examen x = examens.verrouiller(examenId).orElseThrow(() -> new ResourceNotFoundException("Concours introuvable"));
        if (!ouvert(x)) {
            throw new BusinessException("Les inscriptions a ce concours sont closes");
        }
        String telephone = d.telephone().replaceAll("[^0-9+]", "");
        if (telephone.length() < 8) {
            throw new BusinessException("Numero de telephone invalide");
        }
        if (inscriptions.existsByExamenIdAndTelephoneAndStatutIn(examenId, telephone, TIENNENT_UNE_PLACE)) {
            throw new BusinessException("Ce numero est deja inscrit a ce concours (ou son paiement est en attente :"
                    + " validez-le sur le telephone, ou attendez son expiration pour recommencer)");
        }
        if (x.getPlacesMax() != null
                && inscriptions.countByExamenIdAndStatutIn(examenId, TIENNENT_UNE_PLACE) >= x.getPlacesMax()) {
            throw new BusinessException("Plus de place disponible pour ce concours");
        }
        // Le plafond d'eleves de l'abonnement s'applique aux candidats : verifie avant de faire payer.
        limites.verifierLimite(Ressource.ELEVES);
        boolean gratuite = x.getFraisInscription().signum() == 0;
        String telPaiement = null;
        String reseau = null;
        if (!gratuite) {
            if (!payGate.actif()) {
                throw new BusinessException("Le paiement en ligne n'est pas disponible : contactez l'etablissement");
            }
            reseau = d.reseau() == null ? "" : d.reseau().trim().toUpperCase();
            if (!reseau.equals(PayGateClient.FLOOZ) && !reseau.equals(PayGateClient.TMONEY)) {
                throw new BusinessException("Choisissez Flooz ou T-Money");
            }
            telPaiement = numeroMobileMoney(d.telephonePaiement() == null || d.telephonePaiement().isBlank()
                    ? telephone : d.telephonePaiement());
        }
        byte[] brut = new byte[32];
        hasard.nextBytes(brut);
        String jeton = HexFormat.of().formatHex(brut);
        Inscription i = new Inscription();
        i.setExamenId(examenId);
        i.setNom(d.nom().trim().toUpperCase());
        i.setPrenom(d.prenom() == null || d.prenom().isBlank() ? null : d.prenom().trim());
        i.setDateNaissance(d.dateNaissance());
        i.setTelephone(telephone);
        i.setEmail(d.email() == null || d.email().isBlank() ? null : d.email().trim());
        i.setMontant(x.getFraisInscription());
        i.setReseau(reseau);
        i.setTelephonePaiement(telPaiement);
        i.setJetonEmpreinte(SecuritePresence.sha256(jeton));
        if (!gratuite) {
            byte[] id = new byte[12];
            hasard.nextBytes(id);
            i.setPaygateIdentifiant("CON" + HexFormat.of().withUpperCase().formatHex(id));
        }
        i = inscriptions.save(i);
        Etablissement etab = structure.etablissement(etablissementId);
        String lien = lienSuivi(etab.getCodePublic(), jeton);
        notifications.whatsapp(x.getEntrepriseId(), telephone, etab.getNom() + " : inscription de " + i.nomComplet()
                + " au concours « " + x.getTitre() + " » enregistree. Suivez-la et recuperez vos identifiants ici : " + lien,
                "CONCOURS_INSCRIPTION");
        if (i.getEmail() != null) {
            notifications.email(x.getEntrepriseId(), i.getEmail(), "Inscription au concours " + x.getTitre(),
                    "Bonjour,\n\nVotre inscription au concours « " + x.getTitre() + " » (" + etab.getNom()
                            + ") est enregistree.\nSuivez-la et recuperez vos identifiants de connexion ici :\n" + lien
                            + "\n\nGardez ce lien : il est personnel.", "CONCOURS_INSCRIPTION");
        }
        if (gratuite) {
            regler(i, x, null, null);
        }
        return new Preparee(i.getId(), jeton, i.getPaygateIdentifiant(), x.getFraisInscription().longValue(), telPaiement,
                reseau, "Inscription concours " + x.getTitre(), gratuite);
    }

    void demandeRefusee(Long inscriptionId) {
        inscriptions.findById(inscriptionId).filter(i -> i.getStatut() == StatutInscription.EN_ATTENTE)
                .ifPresent(i -> i.setStatut(StatutInscription.ECHOUEE));
    }

    void demandeEnvoyee(Long inscriptionId, String txReference) {
        inscriptions.findById(inscriptionId).ifPresent(i -> i.setTxReference(txReference));
    }

    /** Etat d'un paiement rapporte par PayGate (rappel, verification periodique ou visite du candidat). */
    public void appliquer(String identifiant, PayGateClient.Etat etat) {
        Inscription i = inscriptions.findByPaygateIdentifiant(identifiant).orElse(null);
        if (i == null || i.getStatut() == StatutInscription.PAYEE) {
            return;
        }
        if (etat.statut() == PayGateClient.PAYE) {
            regler(i, examens.findById(i.getExamenId()).orElseThrow(), etat.txReference(), etat.referencePaiement());
        } else if (etat.statut() == PayGateClient.EXPIRE || etat.statut() == PayGateClient.ANNULE) {
            i.setStatut(StatutInscription.ECHOUEE);
        }
    }

    /** Inscription reglee : fiche eleve (sans classe) creee, message au candidat. */
    private void regler(Inscription i, Examen x, String tx, String reference) {
        i.setStatut(StatutInscription.PAYEE);
        i.setPayeeLe(Instant.now());
        if (tx != null) {
            i.setTxReference(tx);
        }
        i.setReferencePaiement(reference);
        if (i.getEleveId() == null) {
            Eleve e = new Eleve();
            e.setEtablissementId(x.getEtablissementId());
            e.setMatricule(nouveauMatricule(x.getEtablissementId()));
            e.setNom(i.getNom());
            e.setPrenom(i.getPrenom());
            e.setDateNaissance(i.getDateNaissance());
            e.setTelephone(i.getTelephone());
            e.setEmail(i.getEmail());
            // Mot de passe inconnu de tous : le vrai est tire a la premiere visite du candidat.
            e.setMotDePasseHash(encodeur.encode(motDePasse() + motDePasse()));
            e.setMotDePasseAChanger(true);
            e = eleves.save(e);
            i.setEleveId(e.getId());
        }
        if (i.getMontant().signum() > 0) {
            notifications.whatsapp(x.getEntrepriseId(), i.getTelephone(), "Paiement recu pour le concours « " + x.getTitre()
                    + " ». Ouvrez le lien de suivi recu a l'inscription pour obtenir vos identifiants de connexion.",
                    "CONCOURS_PAIEMENT");
        }
    }

    /** Page de suivi du candidat ; les identifiants sont tires et montres une seule fois. */
    public Suivi suivi(Long etablissementId, String jeton) {
        Inscription i = parJeton(jeton);
        Examen x = examens.findById(i.getExamenId()).orElseThrow();
        if (!x.getEtablissementId().equals(etablissementId)) {
            throw new ResourceNotFoundException("Inscription introuvable");
        }
        Etablissement etab = structure.etablissement(etablissementId);
        String matricule = null;
        String motDePasse = null;
        String message;
        switch (i.getStatut()) {
            case EN_ATTENTE -> message = "Validez le paiement de " + i.getMontant().toPlainString()
                    + " FCFA sur votre telephone (" + i.getReseau() + "), puis patientez : cette page se met a jour.";
            case ECHOUEE -> message = "Le paiement n'a pas abouti (expire, annule ou refuse). Vous pouvez vous reinscrire.";
            default -> {
                Eleve e = eleves.findById(i.getEleveId()).orElseThrow();
                matricule = e.getMatricule();
                if (!i.isIdentifiantsRemis()) {
                    motDePasse = motDePasse();
                    e.setMotDePasseHash(encodeur.encode(motDePasse));
                    e.setMotDePasseAChanger(true);
                    i.setIdentifiantsRemis(true);
                    message = "Inscription confirmee. Notez vos identifiants : le mot de passe n'est affiche qu'une fois.";
                } else {
                    message = "Inscription confirmee. Mot de passe deja affiche : en cas d'oubli, demandez a l'etablissement de le reinitialiser.";
                }
            }
        }
        return new Suivi(null, i.getStatut().name(), x.getTitre(), i.getMontant(), message, etab.getCodePublic(), matricule,
                motDePasse, x.getDebut(), x.getFin());
    }

    @Transactional(readOnly = true)
    Inscription parJeton(String jeton) {
        if (jeton == null || !jeton.matches("^[a-f0-9]{64}$")) {
            throw new ResourceNotFoundException("Inscription introuvable");
        }
        return inscriptions.findByJetonEmpreinte(SecuritePresence.sha256(jeton))
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
    }

    // ================================================================ cote etablissement

    @Transactional(readOnly = true)
    public ListeInscriptions liste(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        if (!perimetre.arbitre(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Reserve a l'administrateur et au prof de l'examen");
        }
        List<Inscription> liste = inscriptions.findByExamenIdOrderByCreeLeDesc(examenId);
        Map<Long, Eleve> parId = eleves.findAllById(liste.stream().map(Inscription::getEleveId)
                .filter(java.util.Objects::nonNull).toList()).stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        List<InscriptionVue> vues = liste.stream().map(i -> new InscriptionVue(i.getId(), i.nomComplet(), i.getTelephone(),
                i.getEmail(), i.getStatut().name(), i.getMontant(), i.getReseau(), i.getCreeLe(), i.getPayeeLe(),
                i.getEleveId() == null || !parId.containsKey(i.getEleveId()) ? null : parId.get(i.getEleveId()).getMatricule(),
                i.getReferencePaiement())).toList();
        BigDecimal encaisse = liste.stream().filter(i -> i.getStatut() == StatutInscription.PAYEE).map(Inscription::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ListeInscriptions(liste.stream().filter(i -> i.getStatut() == StatutInscription.PAYEE).count(),
                liste.stream().filter(i -> i.getStatut() == StatutInscription.EN_ATTENTE).count(), encaisse, vues);
    }

    // ================================================================ outils

    String lienSuivi(String codeEtablissement, String jeton) {
        return urlApplication.replaceAll("/+$", "") + "/concours/" + codeEtablissement + "/suivi/" + jeton;
    }

    private String nouveauMatricule(Long etablissementId) {
        String annee = String.valueOf(LocalDate.now().getYear()).substring(2);
        for (int essai = 0; essai < 30; essai++) {
            String m = "C" + annee + String.format("%05d", hasard.nextInt(100_000));
            if (!eleves.existsByEtablissementIdAndMatriculeIgnoreCase(etablissementId, m)) {
                return m;
            }
        }
        throw new IllegalStateException("Impossible de tirer un matricule libre");
    }

    private String motDePasse() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            s.append(ALPHABET_MOT_DE_PASSE.charAt(hasard.nextInt(ALPHABET_MOT_DE_PASSE.length())));
        }
        return s.toString();
    }

    /** Numero mobile money togolais : les 8 chiffres locaux. */
    static String numeroMobileMoney(String saisi) {
        String chiffres = saisi == null ? "" : saisi.replaceAll("[^0-9]", "");
        if (chiffres.length() == 11 && chiffres.startsWith("228")) {
            chiffres = chiffres.substring(3);
        }
        if (!chiffres.matches("^[279]\\d{7}$")) {
            throw new BusinessException("Numero mobile money invalide : 8 chiffres commencant par 2, 7 ou 9");
        }
        return chiffres;
    }
}
