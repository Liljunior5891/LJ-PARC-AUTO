package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tableau de bord de l'hotel : occupation, revenu et arrivees du jour.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class TableauBordHotelService {

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final PaiementHotelRepository paiements;
    private final TacheHotelRepository taches;
    private final NoteSejourService notesSejour;
    private final PlanningHotelService planningHotel;

    public record TableauBord(int chambres, int occupees, int arriveesAttendues, int departsAttendus, int enRetard,
                              int sales, int horsService, int tachesOuvertes, BigDecimal tauxOccupation,
                              BigDecimal nuitsVendues, BigDecimal chiffreHebergement, BigDecimal prixMoyen,
                              BigDecimal revpar, BigDecimal encaisse, BigDecimal soldesOuverts,
                              List<PlanningHotelService.ReservationVue> arrivees, List<PlanningHotelService.ReservationVue> departs,
                              int propres, List<PointJour> parJour, List<ParType> parType) {
    }

    /** Une nuit de la periode : chambres occupees, hebergement de la nuit et argent encaisse ce jour. */
    public record PointJour(LocalDate date, int occupees, BigDecimal hebergement, BigDecimal encaisse) {
    }

    public record ParType(String type, long nuits, BigDecimal chiffre) {
    }

    @Transactional(readOnly = true)
    public TableauBord tableauBord(LocalDate du, LocalDate au) {
        LocalDate jour = SejoursService.aujourdhui();
        List<Chambre> actives = chambres.findAllByOrderByNumeroAsc().stream().filter(Chambre::isActif).toList();
        List<ReservationHotel> ouvertes = reservations.findByStatutInOrderByArriveeAsc(List.of("CONFIRMEE", "EN_COURS"));
        List<ReservationHotel> arrivees = ouvertes.stream().filter(r -> "CONFIRMEE".equals(r.getStatut())
                && !r.getArrivee().isAfter(jour)).toList();
        List<ReservationHotel> departs = ouvertes.stream().filter(r -> "EN_COURS".equals(r.getStatut())
                && !r.getDepart().isAfter(jour)).toList();
        long jours = ChronoUnit.DAYS.between(du, au) + 1;
        BigDecimal nuitsVendues = BigDecimal.ZERO;
        BigDecimal ca = BigDecimal.ZERO;
        int[] occupeesJour = new int[(int) jours];
        BigDecimal[] hebergementJour = new BigDecimal[(int) jours];
        java.util.Arrays.fill(hebergementJour, BigDecimal.ZERO);
        Map<Long, Long> typeDeChambre = new HashMap<>();
        chambres.findAll().forEach(c -> typeDeChambre.put(c.getId(), c.getTypeId()));
        Map<Long, String> nomsTypes = new HashMap<>();
        types.findAll().forEach(t -> nomsTypes.put(t.getId(), t.getNom()));
        Map<String, long[]> nuitsType = new java.util.TreeMap<>();
        Map<String, BigDecimal> chiffreType = new HashMap<>();
        for (ReservationHotel r : reservations.periode(du, au)) {
            if (!Set.of("CONFIRMEE", "EN_COURS", "TERMINEE").contains(r.getStatut())) {
                continue;
            }
            LocalDate a = r.getArrivee().isBefore(du) ? du : r.getArrivee();
            LocalDate d = r.getDepart().isAfter(au.plusDays(1)) ? au.plusDays(1) : r.getDepart();
            long dans = ChronoUnit.DAYS.between(a, d);
            int total = DisponibiliteHotelService.nuits(r);
            if (dans <= 0 || total == 0) {
                continue;
            }
            nuitsVendues = nuitsVendues.add(BigDecimal.valueOf(dans));
            BigDecimal part = r.getMontantNuits().subtract(r.getRemise()).multiply(BigDecimal.valueOf(dans))
                    .divide(BigDecimal.valueOf(total), 0, java.math.RoundingMode.HALF_UP);
            ca = ca.add(part);
            BigDecimal parNuit = r.getMontantNuits().subtract(r.getRemise())
                    .divide(BigDecimal.valueOf(total), 2, java.math.RoundingMode.HALF_UP);
            for (LocalDate n = a; n.isBefore(d); n = n.plusDays(1)) {
                int i = (int) ChronoUnit.DAYS.between(du, n);
                occupeesJour[i]++;
                hebergementJour[i] = hebergementJour[i].add(parNuit);
            }
            String type = nomsTypes.getOrDefault(typeDeChambre.get(r.getChambreId()), "?");
            nuitsType.computeIfAbsent(type, k -> new long[1])[0] += dans;
            chiffreType.merge(type, part, BigDecimal::add);
        }
        BigDecimal capacite = BigDecimal.valueOf(actives.size() * jours);
        List<PaiementHotel> recus = paiements.findByDatePaiementBetweenOrderByDatePaiementDescIdDesc(du, au).stream()
                .filter(p -> "VALIDE".equals(p.getStatut())).toList();
        BigDecimal encaisse = recus.stream().map(PaiementHotel::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<LocalDate, BigDecimal> encaisseJour = new HashMap<>();
        recus.forEach(p -> encaisseJour.merge(p.getDatePaiement(), p.getMontant(), BigDecimal::add));
        List<PointJour> parJour = new ArrayList<>();
        for (int i = 0; i < jours; i++) {
            LocalDate n = du.plusDays(i);
            parJour.add(new PointJour(n, occupeesJour[i], hebergementJour[i].setScale(0, java.math.RoundingMode.HALF_UP),
                    encaisseJour.getOrDefault(n, BigDecimal.ZERO)));
        }
        List<ParType> parType = nuitsType.entrySet().stream()
                .map(e -> new ParType(e.getKey(), e.getValue()[0], chiffreType.get(e.getKey()))).toList();
        List<ReservationHotel> enCours = ouvertes.stream().filter(r -> "EN_COURS".equals(r.getStatut())).toList();
        BigDecimal soldes = notesSejour.folios(enCours).values().stream().map(NoteSejourService.Folio::solde).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TableauBord(actives.size(), enCours.size(),
                (int) arrivees.stream().filter(r -> r.getArrivee().equals(jour)).count(),
                departs.size(),
                (int) arrivees.stream().filter(r -> r.getArrivee().isBefore(jour)).count(),
                (int) actives.stream().filter(c -> "SALE".equals(c.getEtat()) || "EN_NETTOYAGE".equals(c.getEtat())).count(),
                (int) actives.stream().filter(c -> "HORS_SERVICE".equals(c.getEtat())).count(),
                taches.findByStatutNotOrderByIdAsc("FAITE").size(),
                capacite.signum() == 0 ? BigDecimal.ZERO : nuitsVendues.multiply(BigDecimal.valueOf(100))
                        .divide(capacite, 1, java.math.RoundingMode.HALF_UP),
                nuitsVendues, ca,
                nuitsVendues.signum() == 0 ? BigDecimal.ZERO : ca.divide(nuitsVendues, 0, java.math.RoundingMode.HALF_UP),
                capacite.signum() == 0 ? BigDecimal.ZERO : ca.divide(capacite, 0, java.math.RoundingMode.HALF_UP),
                encaisse, soldes, planningHotel.vues(arrivees), planningHotel.vues(departs),
                (int) actives.stream().filter(c -> "PROPRE".equals(c.getEtat())).count(), parJour, parType);
    }
}
