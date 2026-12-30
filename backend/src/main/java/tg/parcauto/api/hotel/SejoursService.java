package tg.parcauto.api.hotel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Sejour du client : arrivee, changement de date et depart.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SejoursService {

    public static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final TacheHotelRepository taches;
    private final NumerotationService numerotation;
    private final JdbcTemplate jdbc;
    private final EncaissementHotelService encaissementsHotel;
    private final NoteSejourService notesSejour;
    private final ReservationHotelService reservationsHotel;

    public static LocalDate aujourdhui() {
        return LocalDate.now(FUSEAU);
    }

    public record Arrivee(@NotBlank @Size(max = 40) String pieceType, @NotBlank @Size(max = 60) String pieceNumero,
                          @Size(max = 60) String nationalite, boolean forcer) {
    }

    public ReservationHotel arriver(Long id, Arrivee a) {
        ReservationHotel x = reservationsHotel.charger(id);
        if (!"CONFIRMEE".equals(x.getStatut())) {
            throw new BusinessException("Cette reservation n'attend pas d'arrivee");
        }
        if (x.getArrivee().isAfter(aujourdhui())) {
            throw new BusinessException("Arrivee prevue le " + x.getArrivee() + " : modifiez d'abord les dates");
        }
        Chambre c = chambres.verrouiller(x.getChambreId()).orElseThrow();
        if ("HORS_SERVICE".equals(c.getEtat())) {
            throw new BusinessException("La chambre " + c.getNumero() + " est hors service : changez de chambre");
        }
        if (!"PROPRE".equals(c.getEtat()) && !a.forcer()) {
            throw new BusinessException("La chambre " + c.getNumero() + " n'est pas encore prete (" + c.getEtat().toLowerCase()
                    .replace('_', ' ') + ")");
        }
        reservations.findByStatutOrderByArriveeAsc("EN_COURS").stream()
                .filter(o -> o.getChambreId().equals(c.getId())).findFirst().ifPresent(o -> {
                    throw new BusinessException("La chambre " + c.getNumero() + " est encore occupee par " + o.getClientNom()
                            + " (" + o.getNumero() + ") : faites son depart d'abord");
                });
        // Arrivee en retard : les nuits manquees ne sont plus dues que si la reservation est modifiee.
        x.setPieceType(a.pieceType().trim());
        x.setPieceNumero(a.pieceNumero().trim());
        if (ConfigurationHotelService.vide(a.nationalite()) != null) {
            x.setNationalite(a.nationalite().trim());
        }
        x.setStatut("EN_COURS");
        x.setArriveLe(Instant.now());
        return x;
    }

    public record ClientPresent(@NotNull @Valid ReservationHotelService.ReservationRequete reservation, @NotNull @Valid Arrivee arrivee,
                                @Valid EncaissementHotelService.PaiementRequete paiement) {
    }

    /** Client sans reservation : chambre prise, arrivee et paiement eventuel d'un seul geste, ou rien du tout. */
    public ReservationHotel installer(ClientPresent c, String auteur) {
        ReservationHotel x = reservationsHotel.enregistrer(c.reservation(), "RECEPTION");
        arriver(x.getId(), c.arrivee());
        if (c.paiement() != null) {
            encaissementsHotel.encaisser(x.getId(), c.paiement(), auteur);
        }
        return x;
    }

    /** Le client part avant ou apres la date prevue : le depart devient aujourd'hui et les nuits sont recalculees. */
    public ReservationHotel ajusterDepart(Long id) {
        ReservationHotel x = reservationsHotel.charger(id);
        if (!"EN_COURS".equals(x.getStatut())) {
            throw new BusinessException("Le client n'est pas en sejour");
        }
        LocalDate jour = aujourdhui();
        LocalDate depart = jour.isAfter(x.getArrivee()) ? jour : x.getArrivee().plusDays(1);
        if (depart.equals(x.getDepart())) {
            return x;
        }
        // Verrou : une reservation prise en meme temps sur la chambre passe avant ou apres, jamais par-dessus.
        chambres.verrouiller(x.getChambreId());
        if (depart.isAfter(x.getDepart()) && reservations.chevauche(x.getChambreId(), x.getId(), x.getDepart(), depart)) {
            throw new BusinessException("La chambre est reservee apres le depart prevu : changez le client de chambre");
        }
        x.setDepart(depart);
        reservationsHotel.tarifer(x, types.findById(chambres.findById(x.getChambreId()).orElseThrow().getTypeId()).orElseThrow());
        if (x.getRemise().compareTo(x.getMontantNuits()) > 0) {
            x.setRemise(x.getMontantNuits());
        }
        return x;
    }

    /** Depart : note soldee, facture numerotee, chambre a faire. */
    public ReservationHotel partir(Long id) {
        // Verrou : une vente mise sur la chambre en meme temps attend la fin du depart, puis est refusee.
        ReservationHotel x = reservations.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
        if (!"EN_COURS".equals(x.getStatut())) {
            throw new BusinessException("Le client n'est pas en sejour");
        }
        LocalDate jour = aujourdhui();
        // Arrive et reparti le meme jour : une nuit due, depart au lendemain accepte.
        boolean memeJour = x.getArrivee().equals(jour) && x.getDepart().equals(jour.plusDays(1));
        if (!x.getDepart().equals(jour) && !memeJour) {
            throw new BusinessException("Depart prevu le " + x.getDepart() + " : ajustez d'abord la date de depart");
        }
        Integer commandes = jdbc.queryForObject("select count(*) from pdv_commande where entreprise_id = ? and sejour_id = ?"
                + " and statut = 'OUVERTE'", Integer.class, ContexteEntreprise.exiger(), id);
        if (commandes != null && commandes > 0) {
            throw new BusinessException("Une commande du restaurant est encore ouverte pour cette chambre : "
                    + "faites-la encaisser ou annuler avant le depart");
        }
        NoteSejourService.Folio f = notesSejour.folio(x);
        if (f.solde().signum() > 0) {
            throw new BusinessException("Reste a payer : " + f.solde().toPlainString() + " F");
        }
        if (f.solde().signum() < 0) {
            throw new BusinessException("Trop percu de " + f.solde().negate().toPlainString() + " F : annulez le paiement en trop");
        }
        x.setMontantExtras(f.extras());
        x.setStatut("TERMINEE");
        x.setPartiLe(Instant.now());
        x.setFactureNumero(numerotation.prochainNumero("FHT"));
        Chambre c = chambres.findById(x.getChambreId()).orElseThrow();
        if (!"HORS_SERVICE".equals(c.getEtat())) {
            c.setEtat("SALE");
        }
        if (!taches.existsByChambreIdAndTypeAndStatutNot(c.getId(), "MENAGE", "FAITE")) {
            TacheHotel t = new TacheHotel();
            t.setChambreId(c.getId());
            t.setType("MENAGE");
            t.setDescription("Depart de " + x.getClientNom() + " (" + x.getNumero() + ")");
            taches.save(t);
        }
        return x;
    }
}
