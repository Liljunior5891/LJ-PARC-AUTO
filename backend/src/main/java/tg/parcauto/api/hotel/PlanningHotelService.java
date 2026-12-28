package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reservations telles qu'on les affiche : listes et planning des chambres.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PlanningHotelService {

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final ConfigurationHotelService config;
    private final NoteSejourService notesSejour;

    public record ReservationVue(Long id, String numero, Long chambreId, String chambre, String typeNom, LocalDate arrivee,
                                 LocalDate depart, int nuits, int adultes, int enfants, String clientNom, String telephone,
                                 String email, String nationalite, String pieceType, String pieceNumero, String statut,
                                 String origine, String note, Instant arriveLe, Instant partiLe, String factureNumero,
                                 String motifAnnulation, BigDecimal total, BigDecimal paye, BigDecimal solde,
                                 BigDecimal acompteDemande) {
    }

    public ReservationVue vue(ReservationHotel x) {
        return vues(List.of(x)).get(0);
    }

    @Transactional(readOnly = true)
    public List<ReservationVue> vues(List<ReservationHotel> liste) {
        Map<Long, NoteSejourService.Folio> f = notesSejour.folios(liste);
        Map<Long, Chambre> ch = chambres.findAll().stream().collect(Collectors.toMap(Chambre::getId, Function.identity()));
        Map<Long, String> ty = types.findAll().stream().collect(Collectors.toMap(TypeChambre::getId, TypeChambre::getNom));
        return liste.stream().map(x -> {
            Chambre c = ch.get(x.getChambreId());
            NoteSejourService.Folio o = f.get(x.getId());
            return new ReservationVue(x.getId(), x.getNumero(), x.getChambreId(), c.getNumero(), ty.get(c.getTypeId()),
                    x.getArrivee(), x.getDepart(), DisponibiliteHotelService.nuits(x), x.getAdultes(), x.getEnfants(), x.getClientNom(), x.getTelephone(),
                    x.getEmail(), x.getNationalite(), x.getPieceType(), x.getPieceNumero(), x.getStatut(), x.getOrigine(),
                    x.getNote(), x.getArriveLe(), x.getPartiLe(), x.getFactureNumero(), x.getMotifAnnulation(), o.total(),
                    o.paye(), o.solde(), x.getAcompteDemande());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<ReservationVue> liste(LocalDate du, LocalDate au) {
        return vues(du == null ? reservations.findTop300ByOrderByArriveeDescIdDesc()
                : reservations.findByArriveeBetweenOrderByArriveeDescIdDesc(du, au));
    }

    /** Sejours en cours et arrivees attendues : le travail de la reception. */
    @Transactional(readOnly = true)
    public List<ReservationVue> actives() {
        return vues(reservations.findByStatutInOrderByArriveeAsc(List.of("EN_ATTENTE_PAIEMENT", "CONFIRMEE", "EN_COURS")));
    }

    public record Planning(List<ConfigurationHotelService.ChambreVue> chambres, List<ReservationVue> reservations) {
    }

    @Transactional(readOnly = true)
    public Planning planning(LocalDate du, LocalDate au) {
        return new Planning(config.chambres().stream().filter(ConfigurationHotelService.ChambreVue::actif).toList(),
                vues(reservations.periode(du, au)));
    }
}
