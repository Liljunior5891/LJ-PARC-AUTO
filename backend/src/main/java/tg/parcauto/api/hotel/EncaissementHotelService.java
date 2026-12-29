package tg.parcauto.api.hotel;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Paiements des sejours.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EncaissementHotelService {

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final PaiementHotelRepository paiements;
    private final NumerotationService numerotation;
    private final NoteSejourService notesSejour;

    public record PaiementRequete(@NotNull @Positive BigDecimal montant,
                                  @NotNull @Pattern(regexp = "ESPECES|MOBILE_MONEY|CARTE|VIREMENT|CHEQUE") String mode,
                                  @Size(max = 80) String reference, LocalDate datePaiement) {
    }

    public PaiementHotel encaisser(Long reservationId, PaiementRequete r, String auteur) {
        // Verrou : deux encaissements simultanes, ou un depart en cours, passent l'un apres l'autre.
        ReservationHotel x = reservations.verrouiller(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
        if (!Set.of("CONFIRMEE", "EN_COURS", "EN_ATTENTE_PAIEMENT").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        if ("EN_ATTENTE_PAIEMENT".equals(x.getStatut()) && x.getPaygateIdentifiant() != null) {
            // Le client peut encore valider sur son telephone : son paiement doit trouver la reservation telle quelle.
            throw new BusinessException("Paiement mobile money en cours pour cette reservation en ligne : attendez sa confirmation"
                    + " ou son expiration (2 h au plus)");
        }
        NoteSejourService.Folio f = notesSejour.folio(x);
        if (r.montant().compareTo(f.solde()) > 0) {
            throw new BusinessException("Le montant depasse le reste a payer (" + f.solde().toPlainString() + " F)");
        }
        LocalDate date = r.datePaiement() == null ? SejoursService.aujourdhui() : r.datePaiement();
        if (date.isAfter(SejoursService.aujourdhui())) {
            throw new BusinessException("La date du paiement ne peut pas etre dans le futur");
        }
        if ("EN_ATTENTE_PAIEMENT".equals(x.getStatut())) {
            x.setStatut("CONFIRMEE");
        }
        return enregistrerPaiement(x, r.montant(), r.mode(), ConfigurationHotelService.vide(r.reference()), date, auteur);
    }

    PaiementHotel enregistrerPaiement(ReservationHotel x, BigDecimal montant, String mode, String reference, LocalDate date,
                                      String auteur) {
        PaiementHotel p = new PaiementHotel();
        p.setNumero(numerotation.prochainNumero("RHT"));
        p.setReservationId(x.getId());
        p.setMontant(montant);
        p.setMode(mode);
        p.setReference(reference);
        p.setDatePaiement(date);
        p.setAuteur(auteur);
        return paiements.save(p);
    }

    public PaiementHotel annulerPaiement(Long id, String motif, String auteur) {
        PaiementHotel p = paiements.findById(id).orElseThrow(() -> new ResourceNotFoundException("Paiement introuvable"));
        if (!"VALIDE".equals(p.getStatut())) {
            throw new BusinessException("Ce paiement est deja annule");
        }
        if (ConfigurationHotelService.vide(motif) == null) {
            throw new BusinessException("Indiquez le motif de l'annulation");
        }
        ReservationHotel x = reservations.verrouiller(p.getReservationId()).orElseThrow();
        if (!Set.of("CONFIRMEE", "EN_COURS", "EN_ATTENTE_PAIEMENT").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        p.setStatut("ANNULE");
        p.setAnnuleLe(Instant.now());
        p.setAnnulePar(auteur);
        p.setMotifAnnulation(motif.trim());
        return p;
    }

    @Transactional(readOnly = true)
    public List<PaiementHotel> paiementsDe(Long reservationId) {
        return paiements.findByReservationIdOrderByDatePaiementAscIdAsc(reservationId);
    }

    public record EncaissementVue(Long id, String numero, LocalDate datePaiement, BigDecimal montant, String mode,
                                  String reference, String auteur, String statut, Long reservationId,
                                  String reservationNumero, String client, String chambre) {
    }

    @Transactional(readOnly = true)
    public List<EncaissementVue> journal(LocalDate du, LocalDate au) {
        List<PaiementHotel> l = paiements.findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(du, au);
        Map<Long, ReservationHotel> rs = reservations.findAllById(l.stream().map(PaiementHotel::getReservationId).distinct().toList())
                .stream().collect(Collectors.toMap(ReservationHotel::getId, Function.identity()));
        Map<Long, String> numeros = chambres.findAll().stream().collect(Collectors.toMap(Chambre::getId, Chambre::getNumero));
        return l.stream().map(p -> {
            ReservationHotel x = rs.get(p.getReservationId());
            return new EncaissementVue(p.getId(), p.getNumero(), p.getDatePaiement(), p.getMontant(), p.getMode(),
                    p.getReference(), p.getAuteur(), p.getStatut(), x.getId(), x.getNumero(), x.getClientNom(),
                    numeros.get(x.getChambreId()));
        }).toList();
    }
}
