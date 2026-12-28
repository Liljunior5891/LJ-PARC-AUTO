package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Note du client : nuitees, extras, ventes portees sur la chambre et ce qui reste a payer.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class NoteSejourService {

    private final ExtraSejourRepository extras;
    private final PaiementHotelRepository paiements;
    private final JdbcTemplate jdbc;

    public record LigneFolio(String type, LocalDate date, String libelle, BigDecimal quantite, BigDecimal prixUnitaire,
                             BigDecimal montant, Long extraId, String reference, boolean annulee) {
    }

    public record Folio(BigDecimal nuits, BigDecimal taxe, BigDecimal extras, BigDecimal restaurant, BigDecimal remise,
                        BigDecimal total, BigDecimal paye, BigDecimal solde, List<LigneFolio> lignes) {
    }

    @Transactional(readOnly = true)
    public Folio folio(ReservationHotel x) {
        return folios(List.of(x)).get(x.getId());
    }

    /** Notes de plusieurs sejours en quelques requetes. */
    @Transactional(readOnly = true)
    public Map<Long, Folio> folios(Collection<ReservationHotel> liste) {
        Map<Long, Folio> res = new HashMap<>();
        if (liste.isEmpty()) {
            return res;
        }
        List<Long> ids = liste.stream().map(ReservationHotel::getId).toList();
        Map<Long, List<ExtraSejour>> ex = extras.findByReservationIdInAndStatut(ids, "VALIDE").stream()
                .collect(Collectors.groupingBy(ExtraSejour::getReservationId));
        Map<Long, BigDecimal> payes = new HashMap<>();
        paiements.findByReservationIdInAndStatut(ids, "VALIDE")
                .forEach(p -> payes.merge(p.getReservationId(), p.getMontant(), BigDecimal::add));
        Map<Long, List<VenteChambre>> ventes = ventesSurChambres(ids);
        for (ReservationHotel x : liste) {
            List<LigneFolio> l = new ArrayList<>();
            int n = DisponibiliteHotelService.nuits(x);
            if ("NO_SHOW".equals(x.getStatut())) {
                l.add(new LigneFolio("NUITS", x.getArrivee(), "Acompte conserve (client non venu)", BigDecimal.ONE,
                        x.getMontantNuits(), x.getMontantNuits(), null, null, false));
            } else {
                l.add(new LigneFolio("NUITS", x.getArrivee(), "Hébergement : " + n + " nuit(s)", BigDecimal.valueOf(n),
                        n == 0 ? BigDecimal.ZERO : x.getMontantNuits().divide(BigDecimal.valueOf(n), 2, java.math.RoundingMode.HALF_UP),
                        x.getMontantNuits(), null, null, false));
                if (x.getMontantTaxe().signum() > 0) {
                    l.add(new LigneFolio("TAXE", x.getArrivee(), "Taxe de séjour", BigDecimal.ONE, x.getMontantTaxe(),
                            x.getMontantTaxe(), null, null, false));
                }
            }
            BigDecimal totalExtras = BigDecimal.ZERO;
            for (ExtraSejour e : ex.getOrDefault(x.getId(), List.of())) {
                totalExtras = totalExtras.add(e.getMontant());
                l.add(new LigneFolio(e.getLocationId() != null ? "VEHICULE" : "EXTRA", e.getDateExtra(), e.getLibelle(),
                        e.getQuantite(), e.getPrixUnitaire(), e.getMontant(), e.getId(), null, false));
            }
            BigDecimal resto = BigDecimal.ZERO;
            for (VenteChambre v : ventes.getOrDefault(x.getId(), List.of())) {
                resto = resto.add(v.total());
                l.add(new LigneFolio("RESTAURANT", v.date(), "Restaurant / bar — ticket " + v.numero(), BigDecimal.ONE,
                        v.total(), v.total(), null, v.numero(), false));
            }
            if (x.getRemise().signum() > 0) {
                l.add(new LigneFolio("REMISE", x.getArrivee(), "Remise", BigDecimal.ONE, x.getRemise().negate(),
                        x.getRemise().negate(), null, null, false));
            }
            BigDecimal total = x.getMontantNuits().add(x.getMontantTaxe()).add(totalExtras).add(resto).subtract(x.getRemise());
            BigDecimal paye = payes.getOrDefault(x.getId(), BigDecimal.ZERO);
            l.sort(Comparator.comparing(LigneFolio::date));
            res.put(x.getId(), new Folio(x.getMontantNuits(), x.getMontantTaxe(), totalExtras, resto, x.getRemise(), total,
                    paye, total.subtract(paye), l));
        }
        return res;
    }

    record VenteChambre(Long reservationId, String numero, LocalDate date, BigDecimal total) {
    }

    private Map<Long, List<VenteChambre>> ventesSurChambres(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String marques = ids.stream().map(i -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>();
        args.add(ContexteEntreprise.exiger());
        args.addAll(ids);
        return jdbc.query("select sejour_id, numero, date_vente, total from pdv_vente where entreprise_id = ? and statut = 'VALIDEE'"
                        + " and sejour_id in (" + marques + ") order by date_vente",
                (rs, i) -> new VenteChambre(rs.getLong(1), rs.getString(2),
                        rs.getTimestamp(3).toInstant().atZone(SejoursService.FUSEAU).toLocalDate(), rs.getBigDecimal(4)), args.toArray())
                .stream().collect(Collectors.groupingBy(VenteChambre::reservationId));
    }

    BigDecimal paye(Long reservationId) {
        return paiements.findByReservationIdInAndStatut(List.of(reservationId), "VALIDE").stream()
                .map(PaiementHotel::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
