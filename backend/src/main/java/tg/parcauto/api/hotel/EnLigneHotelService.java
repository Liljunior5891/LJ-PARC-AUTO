package tg.parcauto.api.hotel;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.SecuritePresence;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * Reservation en ligne, ecrite en transactions courtes : la demande de paiement
 * PayGate part entre elles ({@link ReservationEnLigne}). La chambre est tenue des
 * l'enregistrement ; un acompte qui n'aboutit pas la libere.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EnLigneHotelService {

    /** Motif d'une chambre rendue sans nouvelle de PayGate : l'acompte reste verifie quelques jours. */
    static final String SANS_NOUVELLE = "Acompte en ligne non paye dans les deux heures";

    private final ConfigurationHotelService config;
    private final DisponibiliteHotelService disponibilitesHotel;
    private final ReservationHotelService reservationsHotel;
    private final EncaissementHotelService encaissementsHotel;
    private final PlanningHotelService planningHotel;
    private final ReservationHotelRepository reservations;
    private final TypeChambreRepository types;
    private final ChambreRepository chambres;
    private final NotificationService notifications;
    private final SocieteService societe;
    private final PayGateClient payGate;
    private final SecureRandom hasard = new SecureRandom();

    @Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    public record Hotel(String code, String nom, String adresse, String ville, String telephone, String description,
                        String logo, LocalTime heureArrivee, LocalTime heureDepart, BigDecimal taxeSejour,
                        BigDecimal acomptePourcent, boolean paiementArrivee, boolean paiementEnLigne) {
    }

    @Transactional(readOnly = true)
    public Hotel hotel() {
        ReglageHotel r = config.reglage();
        var s = societe.lire();
        return new Hotel(r.getCodePublic(), s.nom(), s.adresse(), s.ville(),
                r.getTelephonePublic() != null ? r.getTelephonePublic() : s.telephone(), r.getDescriptionPublique(), s.logo(),
                r.getHeureArrivee(), r.getHeureDepart(), r.getTaxeSejour(), r.getAcomptePourcent(), r.isPaiementArrivee(),
                enLigne(r));
    }

    private boolean enLigne(ReglageHotel r) {
        return payGate.actif() && r.getAcomptePourcent().signum() > 0;
    }

    /** Offre publique : prix et nombre de chambres libres, sans leurs numeros. */
    public record Offre(Long typeId, String nom, String description, int capacite, int nuits, BigDecimal total,
                        BigDecimal taxe, int restantes) {
    }

    @Transactional(readOnly = true)
    public List<Offre> offres(LocalDate arrivee, LocalDate depart, int personnes) {
        if (arrivee.isBefore(SejoursService.aujourdhui())) {
            throw new BusinessException("Choisissez une arrivee a partir d'aujourd'hui");
        }
        BigDecimal taxe = config.reglage().getTaxeSejour();
        return disponibilitesHotel.disponibilites(arrivee, depart, personnes).stream()
                .map(t -> new Offre(t.typeId(), t.nom(), t.description(), t.capacite(), t.nuits(), t.total(),
                        TarifsHotel.taxe(taxe, t.nuits(), personnes), t.chambres().size()))
                .toList();
    }

    public record Demande(@NotNull Long typeId, @NotNull LocalDate arrivee, @NotNull LocalDate depart,
                          @Min(1) @Max(20) int adultes, @Min(0) @Max(20) int enfants,
                          @NotBlank @Size(max = 150) String clientNom, @NotBlank @Size(max = 30) String telephone,
                          @Email @Size(max = 150) String email,
                          @NotNull @Pattern(regexp = "ARRIVEE|MOBILE_MONEY") String paiement,
                          @Size(max = 10) String reseau, @Size(max = 30) String telephonePaiement) {
    }

    record Preparee(Long id, String jeton, String identifiant, long acompte, String telephonePaiement, String reseau,
                    String description) {
    }

    /** Enregistre la reservation sur une chambre libre du type choisi. */
    Preparee preparer(Demande d) {
        ReglageHotel g = config.reglage();
        if (!g.isReservationEnLigne()) {
            throw new BusinessException("Cet hotel ne prend pas de reservation en ligne");
        }
        boolean mobile = "MOBILE_MONEY".equals(d.paiement());
        if (mobile && !enLigne(g)) {
            throw new BusinessException("Le paiement en ligne n'est pas disponible : choisissez le paiement a l'arrivee");
        }
        if (!mobile && !g.isPaiementArrivee()) {
            throw new BusinessException("Cet hotel demande un acompte par mobile money pour confirmer la reservation");
        }
        String telephone = d.telephone().replaceAll("[^0-9+]", "");
        if (telephone.length() < 8) {
            throw new BusinessException("Numero de telephone invalide");
        }
        String reseau = null;
        String telPaiement = null;
        if (mobile) {
            reseau = d.reseau() == null ? "" : d.reseau().trim().toUpperCase();
            if (!reseau.equals(PayGateClient.FLOOZ) && !reseau.equals(PayGateClient.TMONEY)) {
                throw new BusinessException("Choisissez Flooz ou T-Money");
            }
            telPaiement = numeroMobileMoney(d.telephonePaiement() == null || d.telephonePaiement().isBlank()
                    ? telephone : d.telephonePaiement());
        }
        TypeChambre type = types.findById(d.typeId()).filter(TypeChambre::isActif)
                .orElseThrow(() -> new ResourceNotFoundException("Type de chambre introuvable"));
        if (d.arrivee().isBefore(SejoursService.aujourdhui())) {
            throw new BusinessException("Choisissez une arrivee a partir d'aujourd'hui");
        }
        List<DisponibiliteHotelService.ChambreLibre> libres = disponibilitesHotel.disponibilites(d.arrivee(), d.depart(), d.adultes()).stream()
                .filter(t -> t.typeId().equals(type.getId())).findFirst().map(DisponibiliteHotelService.TypeDisponible::chambres)
                .orElse(List.of());
        ReservationHotel x = null;
        for (DisponibiliteHotelService.ChambreLibre c : libres) {
            // Chambre verrouillee puis reverifiee : deux clients simultanes ne prennent pas la meme ; prise, la suivante.
            chambres.verrouiller(c.id());
            if (!reservations.chevauche(c.id(), -1L, d.arrivee(), d.depart())) {
                x = reservationsHotel.creer(new ReservationHotelService.ReservationRequete(c.id(), d.arrivee(), d.depart(), d.adultes(),
                        d.enfants(), d.clientNom(), telephone, d.email(), null, null, null, null, null), "EN_LIGNE");
                break;
            }
        }
        if (x == null) {
            throw new BusinessException("Plus de chambre " + type.getNom() + " libre sur ces dates");
        }
        byte[] brut = new byte[32];
        hasard.nextBytes(brut);
        String jeton = HexFormat.of().formatHex(brut);
        x.setJetonEmpreinte(SecuritePresence.sha256(jeton));
        String identifiant = null;
        long acompte = 0;
        if (mobile) {
            BigDecimal du = x.getMontantNuits().add(x.getMontantTaxe());
            BigDecimal a = TarifsHotel.acompte(du, g.getAcomptePourcent());
            byte[] id = new byte[12];
            hasard.nextBytes(id);
            identifiant = "HTL" + HexFormat.of().withUpperCase().formatHex(id);
            x.setStatut("EN_ATTENTE_PAIEMENT");
            x.setAcompteDemande(a);
            x.setPaygateIdentifiant(identifiant);
            x.setReseau(reseau);
            x.setTelephonePaiement(telPaiement);
            acompte = a.longValue();
        }
        String lien = lienSuivi(g.getCodePublic(), jeton);
        String nom = societe.lire().nom();
        notifications.whatsapp(ContexteEntreprise.exiger(), telephone, nom + " : reservation " + x.getNumero() + " ("
                + type.getNom() + ", du " + x.getArrivee() + " au " + x.getDepart() + ") "
                + (mobile ? "en attente de votre acompte de " + acompte + " F." : "confirmee, paiement a l'arrivee.")
                + " Suivez-la ici : " + lien, "HOTEL_RESERVATION");
        if (g.getTelephonePublic() != null) {
            notifications.whatsapp(ContexteEntreprise.exiger(), g.getTelephonePublic(), "Nouvelle reservation en ligne "
                    + x.getNumero() + " : " + x.getClientNom() + ", " + type.getNom() + " du " + x.getArrivee() + " au "
                    + x.getDepart() + ".", "HOTEL_RESERVATION");
        }
        return new Preparee(x.getId(), jeton, identifiant, acompte, telPaiement, reseau,
                "Acompte reservation " + x.getNumero());
    }

    void demandeRefusee(Long id) {
        reservations.findById(id).filter(r -> "EN_ATTENTE_PAIEMENT".equals(r.getStatut())).ifPresent(r -> {
            r.setStatut("ANNULEE");
            r.setMotifAnnulation("Demande de paiement refusee");
        });
    }

    /**
     * Etat du paiement rapporte par PayGate : acompte encaisse, ou chambre liberee. Un acompte debite apres
     * l'annulation confirme a nouveau la reservation si la chambre est encore libre, sinon Nova le rend au client.
     */
    public void appliquer(String identifiant, PayGateClient.Etat etat) {
        ReservationHotel x = reservations.verrouillerPayGate(identifiant).orElse(null);
        // Une reservation en ligne annulee sans acompte recu l'a toujours ete faute de paiement.
        if (x == null || x.getAcomptePayeLe() != null || x.isARembourser()
                || !Set.of("EN_ATTENTE_PAIEMENT", "ANNULEE").contains(x.getStatut())) {
            return;
        }
        if (etat.statut() == PayGateClient.PAYE) {
            if ("ANNULEE".equals(x.getStatut()) && !encoreLibre(x)) {
                x.setARembourser(true);
                x.setMotifAnnulation("Acompte recu trop tard, la chambre n'est plus libre : il sera rembourse");
                if (x.getTelephone() != null) {
                    notifications.whatsapp(ContexteEntreprise.exiger(), x.getTelephone(), "Reservation " + x.getNumero()
                            + " : votre acompte de " + x.getAcompteDemande().toPlainString() + " F est arrive trop tard, la"
                            + " chambre n'est plus libre. Il vous sera rembourse.", "HOTEL_RESERVATION");
                }
                return;
            }
            encaissementsHotel.enregistrerPaiement(x, x.getAcompteDemande(), "MOBILE_MONEY",
                    etat.txReference() != null ? "PayGate " + etat.txReference() : "PayGate", SejoursService.aujourdhui(),
                    "Paiement en ligne");
            x.setAcomptePayeLe(Instant.now());
            x.setStatut("CONFIRMEE");
            x.setMotifAnnulation(null);
            if (x.getTelephone() != null) {
                notifications.whatsapp(ContexteEntreprise.exiger(), x.getTelephone(), "Acompte de "
                        + x.getAcompteDemande().toPlainString() + " F recu : reservation " + x.getNumero()
                        + " confirmee. A bientot !", "HOTEL_RESERVATION");
            }
        } else if (etat.statut() == PayGateClient.EXPIRE || etat.statut() == PayGateClient.ANNULE) {
            x.setStatut("ANNULEE");
            x.setMotifAnnulation("Acompte en ligne non paye");
        }
    }

    private boolean encoreLibre(ReservationHotel x) {
        chambres.verrouiller(x.getChambreId());
        return !x.getArrivee().isBefore(SejoursService.aujourdhui())
                && !reservations.chevauche(x.getChambreId(), x.getId(), x.getArrivee(), x.getDepart());
    }

    /** Sans nouvelle de PayGate apres deux heures, la chambre est rendue. */
    public void liberer(Long id) {
        reservations.verrouiller(id).filter(r -> "EN_ATTENTE_PAIEMENT".equals(r.getStatut())).ifPresent(r -> {
            r.setStatut("ANNULEE");
            r.setMotifAnnulation(SANS_NOUVELLE);
        });
    }

    public record Suivi(String jeton, String numero, String statut, String typeNom, LocalDate arrivee, LocalDate depart,
                        int nuits, int adultes, String clientNom, BigDecimal total, BigDecimal acompte, BigDecimal paye,
                        String reseau, String message) {
    }

    @Transactional(readOnly = true)
    public ReservationHotel parJeton(String jeton) {
        if (jeton == null || !jeton.matches("^[a-f0-9]{64}$")) {
            throw new ResourceNotFoundException("Reservation introuvable");
        }
        return reservations.findByJetonEmpreinte(SecuritePresence.sha256(jeton))
                .orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
    }

    @Transactional(readOnly = true)
    public Suivi suivi(String jeton) {
        ReservationHotel x = parJeton(jeton);
        PlanningHotelService.ReservationVue v = planningHotel.vue(x);
        String message = switch (x.getStatut()) {
            case "EN_ATTENTE_PAIEMENT" -> "Validez l'acompte de " + x.getAcompteDemande().toPlainString()
                    + " F sur votre telephone (" + x.getReseau() + "), puis patientez : cette page se met a jour.";
            case "CONFIRMEE" -> "Reservation confirmee. Presentez-vous a la reception avec une piece d'identite.";
            case "EN_COURS" -> "Bon sejour !";
            case "TERMINEE" -> "Merci de votre visite.";
            case "ANNULEE" -> "Reservation annulee" + (x.getMotifAnnulation() != null ? " : " + x.getMotifAnnulation() : "") + ".";
            default -> "Reservation non honoree.";
        };
        return new Suivi(jeton, x.getNumero(), x.getStatut(), v.typeNom(), x.getArrivee(), x.getDepart(), v.nuits(),
                x.getAdultes(), x.getClientNom(), v.total(), x.getAcompteDemande(), v.paye(), x.getReseau(), message);
    }

    String lienSuivi(String code, String jeton) {
        return urlApplication.replaceAll("/+$", "") + "/hotel-en-ligne/" + code + "/suivi/" + jeton;
    }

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
