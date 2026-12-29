package tg.parcauto.api.hotel;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Reservations de chambres : creation, modification, annulation et client absent.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReservationHotelService {

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final SaisonRepository saisons;
    private final ExtraSejourRepository extras;
    private final ConfigurationHotelService config;
    private final NumerotationService numerotation;
    private final NotificationService notifications;
    private final NoteSejourService notesSejour;

    public record ReservationRequete(@NotNull Long chambreId, @NotNull LocalDate arrivee, @NotNull LocalDate depart,
                                     @Min(1) @Max(20) int adultes, @Min(0) @Max(20) int enfants,
                                     @NotBlank @Size(max = 150) String clientNom, @Size(max = 30) String telephone,
                                     @Email @Size(max = 150) String email, @Size(max = 60) String nationalite,
                                     @Size(max = 40) String pieceType, @Size(max = 60) String pieceNumero,
                                     @DecimalMin("0") BigDecimal remise, @Size(max = 500) String note) {
    }

    public ReservationHotel creer(ReservationRequete r, String origine) {
        ReservationHotel x = enregistrer(r, origine);
        ReglageHotel g = config.reglage();
        if (g.isNotifierClients() && x.getTelephone() != null && "RECEPTION".equals(origine)) {
            String chambre = chambres.findById(x.getChambreId()).orElseThrow().getNumero();
            notifications.whatsapp(ContexteEntreprise.exiger(), x.getTelephone(), "Reservation " + x.getNumero()
                    + " confirmee : chambre " + chambre + ", du " + x.getArrivee() + " au " + x.getDepart()
                    + " (" + DisponibiliteHotelService.nuits(x) + " nuit(s)). Arrivee a partir de " + g.getHeureArrivee() + ".", "HOTEL_RESERVATION");
        }
        return x;
    }

    ReservationHotel enregistrer(ReservationRequete r, String origine) {
        DisponibiliteHotelService.exigerDates(r.arrivee(), r.depart());
        if (r.arrivee().isBefore(SejoursService.aujourdhui())) {
            throw new BusinessException("L'arrivee ne peut pas etre dans le passe");
        }
        Chambre c = chambres.verrouiller(r.chambreId()).orElseThrow(() -> new ResourceNotFoundException("Chambre introuvable"));
        ReservationHotel x = new ReservationHotel();
        x.setNumero(numerotation.prochainNumero("RES"));
        x.setOrigine(origine);
        remplir(x, r, c);
        return reservations.save(x);
    }

    /** Client, dates et chambre ; prix recalcules. Arrive : seuls le depart et la chambre peuvent encore changer. */
    public ReservationHotel modifier(Long id, ReservationRequete r) {
        ReservationHotel x = charger(id);
        if (!Set.of("CONFIRMEE", "EN_COURS", "EN_ATTENTE_PAIEMENT").contains(x.getStatut())) {
            throw new BusinessException("Cette reservation ne peut plus etre modifiee");
        }
        if ("EN_COURS".equals(x.getStatut()) && !r.arrivee().equals(x.getArrivee())) {
            throw new BusinessException("Le client est arrive : la date d'arrivee ne change plus");
        }
        if (!"EN_COURS".equals(x.getStatut()) && r.arrivee().isBefore(SejoursService.aujourdhui()) && !r.arrivee().equals(x.getArrivee())) {
            throw new BusinessException("L'arrivee ne peut pas etre dans le passe");
        }
        DisponibiliteHotelService.exigerDates(r.arrivee(), r.depart());
        Chambre c = chambres.verrouiller(r.chambreId()).orElseThrow(() -> new ResourceNotFoundException("Chambre introuvable"));
        remplir(x, r, c);
        return x;
    }

    private void remplir(ReservationHotel x, ReservationRequete r, Chambre c) {
        if (!c.isActif()) {
            throw new BusinessException("La chambre " + c.getNumero() + " n'est plus utilisee");
        }
        TypeChambre t = types.findById(c.getTypeId()).orElseThrow();
        if (r.adultes() + r.enfants() > t.getCapacite() + 2 || r.adultes() > t.getCapacite()) {
            throw new BusinessException("La chambre " + c.getNumero() + " (" + t.getNom() + ") accueille " + t.getCapacite()
                    + " adulte(s)");
        }
        if (reservations.chevauche(c.getId(), x.getId() == null ? -1L : x.getId(), r.arrivee(), r.depart())) {
            throw new BusinessException("La chambre " + c.getNumero() + " est deja reservee sur ces dates");
        }
        x.setChambreId(c.getId());
        x.setArrivee(r.arrivee());
        x.setDepart(r.depart());
        x.setAdultes(r.adultes());
        x.setEnfants(r.enfants());
        x.setClientNom(r.clientNom().trim());
        x.setTelephone(ConfigurationHotelService.vide(r.telephone()));
        x.setEmail(ConfigurationHotelService.vide(r.email()));
        x.setNationalite(ConfigurationHotelService.vide(r.nationalite()));
        x.setPieceType(ConfigurationHotelService.vide(r.pieceType()));
        x.setPieceNumero(ConfigurationHotelService.vide(r.pieceNumero()));
        x.setNote(ConfigurationHotelService.vide(r.note()));
        tarifer(x, t);
        // Vide a la modification : la remise deja accordee reste.
        BigDecimal remise = r.remise() == null ? x.getRemise() : r.remise();
        if (remise.compareTo(x.getMontantNuits()) > 0) {
            throw new BusinessException("La remise depasse le prix des nuits");
        }
        x.setRemise(remise);
    }

    /** Prix des nuits et taxe de sejour, figes sur la reservation. */
    void tarifer(ReservationHotel x, TypeChambre t) {
        List<TarifsHotel.Nuit> n = TarifsHotel.nuits(t, saisons.findByDebutLessThanEqualAndFinGreaterThanEqual(x.getDepart(),
                x.getArrivee()), x.getArrivee(), x.getDepart());
        x.setMontantNuits(TarifsHotel.total(n));
        x.setMontantTaxe(TarifsHotel.taxe(config.reglage().getTaxeSejour(), n.size(), x.getAdultes()));
    }

    public ReservationHotel annuler(Long id, String motif) {
        ReservationHotel x = verrouiller(id);
        if (!Set.of("CONFIRMEE", "EN_ATTENTE_PAIEMENT").contains(x.getStatut())) {
            throw new BusinessException("Seule une reservation pas encore arrivee s'annule");
        }
        if ("EN_ATTENTE_PAIEMENT".equals(x.getStatut()) && x.getPaygateIdentifiant() != null) {
            // Le client peut encore valider sur son telephone : son paiement doit trouver la reservation telle quelle.
            throw new BusinessException("Paiement mobile money en cours pour cette reservation en ligne : attendez sa confirmation"
                    + " ou son expiration (2 h au plus)");
        }
        if (ConfigurationHotelService.vide(motif) == null) {
            throw new BusinessException("Indiquez le motif de l'annulation");
        }
        if (notesSejour.paye(x.getId()).signum() > 0) {
            throw new BusinessException("Des paiements sont enregistres : annulez-les (remboursement) d'abord, ou marquez un no-show"
                    + " pour garder l'acompte");
        }
        x.setStatut("ANNULEE");
        x.setMotifAnnulation(motif.trim());
        return x;
    }

    /** Client jamais venu : l'acompte verse est garde et devient le montant du sejour. */
    public ReservationHotel noShow(Long id) {
        ReservationHotel x = verrouiller(id);
        if (!"CONFIRMEE".equals(x.getStatut()) || x.getArrivee().isAfter(SejoursService.aujourdhui())) {
            throw new BusinessException("Un no-show se marque a partir du jour d'arrivee, avant l'arrivee du client");
        }
        x.setStatut("NO_SHOW");
        // Les extras prevus ne seront jamais servis : ils sortent de la note.
        extras.findByReservationIdInAndStatut(List.of(x.getId()), "VALIDE").forEach(e -> e.setStatut("ANNULE"));
        x.setMontantNuits(notesSejour.paye(x.getId()));
        x.setMontantTaxe(BigDecimal.ZERO);
        x.setRemise(BigDecimal.ZERO);
        x.setMontantExtras(BigDecimal.ZERO);
        return x;
    }

    /** Un encaissement en cours finit avant l'annulation ou le no-show. */
    private ReservationHotel verrouiller(Long id) {
        return reservations.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
    }

    public ReservationHotel charger(Long id) {
        return reservations.findById(id).orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
    }
}
