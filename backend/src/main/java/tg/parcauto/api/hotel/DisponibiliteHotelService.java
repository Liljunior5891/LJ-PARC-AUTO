package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Chambres libres sur des dates, avec leur prix.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DisponibiliteHotelService {

    /** Statuts qui tiennent la chambre. */
    static final Set<String> OCCUPENT = Set.of("EN_ATTENTE_PAIEMENT", "CONFIRMEE", "EN_COURS");
    private static final int NUITS_MAX = 90;

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final SaisonRepository saisons;

    public record TypeDisponible(Long typeId, String nom, String description, int capacite, int nuits,
                                 BigDecimal total, List<TarifsHotel.Nuit> detail, List<ChambreLibre> chambres) {
    }

    public record ChambreLibre(Long id, String numero, String etage) {
    }

    @Transactional(readOnly = true)
    public List<TypeDisponible> disponibilites(LocalDate arrivee, LocalDate depart, int personnes) {
        exigerDates(arrivee, depart);
        List<ReservationHotel> occupees = reservations.periode(arrivee, depart).stream()
                .filter(r -> OCCUPENT.contains(r.getStatut()) && r.getArrivee().isBefore(depart) && r.getDepart().isAfter(arrivee))
                .toList();
        Set<Long> prises = occupees.stream().map(ReservationHotel::getChambreId).collect(Collectors.toSet());
        List<Saison> s = saisons.findByDebutLessThanEqualAndFinGreaterThanEqual(depart, arrivee);
        Map<Long, List<Chambre>> libres = chambres.findAllByOrderByNumeroAsc().stream()
                .filter(c -> c.isActif() && !"HORS_SERVICE".equals(c.getEtat()) && !prises.contains(c.getId()))
                .collect(Collectors.groupingBy(Chambre::getTypeId));
        List<TypeDisponible> l = new ArrayList<>();
        for (TypeChambre t : types.findAllByOrderByPrixNuitAscNomAsc()) {
            if (!t.isActif() || t.getCapacite() < personnes) {
                continue;
            }
            List<TarifsHotel.Nuit> nuits = TarifsHotel.nuits(t, s, arrivee, depart);
            l.add(new TypeDisponible(t.getId(), t.getNom(), t.getDescription(), t.getCapacite(), nuits.size(),
                    TarifsHotel.total(nuits), nuits, libres.getOrDefault(t.getId(), List.of()).stream()
                    .map(c -> new ChambreLibre(c.getId(), c.getNumero(), c.getEtage())).toList()));
        }
        return l;
    }

    static void exigerDates(LocalDate arrivee, LocalDate depart) {
        if (arrivee == null || depart == null || !depart.isAfter(arrivee)) {
            throw new BusinessException("Le depart doit suivre l'arrivee d'au moins une nuit");
        }
        if (ChronoUnit.DAYS.between(arrivee, depart) > NUITS_MAX) {
            throw new BusinessException("Un sejour depasse " + NUITS_MAX + " nuits : decoupez-le");
        }
    }

    static int nuits(ReservationHotel x) {
        return (int) ChronoUnit.DAYS.between(x.getArrivee(), x.getDepart());
    }
}
