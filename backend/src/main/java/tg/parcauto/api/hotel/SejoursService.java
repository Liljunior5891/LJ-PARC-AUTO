package tg.parcauto.api.hotel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reservations et sejours : disponibilites, reservation, arrivee, depart, note du
 * sejour (nuits, taxe, extras, restaurant mis sur la chambre) et encaissements.
 * Une reservation porte sur une chambre ; un groupe en prend plusieurs.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SejoursService {

    public static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");
    /** Statuts qui tiennent la chambre. */
    static final Set<String> OCCUPENT = Set.of("EN_ATTENTE_PAIEMENT", "CONFIRMEE", "EN_COURS");
    private static final int NUITS_MAX = 90;

    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final SaisonRepository saisons;
    private final ExtraSejourRepository extras;
    private final PaiementHotelRepository paiements;
    private final PrestationRepository prestations;
    private final TacheHotelRepository taches;
    private final ConfigurationHotelService config;
    private final NumerotationService numerotation;
    private final NotificationService notifications;
    private final ModuleService modules;
    private final JdbcTemplate jdbc;

    public static LocalDate aujourdhui() {
        return LocalDate.now(FUSEAU);
    }

    // ------------------------------------------------------------- disponibilites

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

    // ------------------------------------------------------------- reservation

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
                    + " (" + nuits(x) + " nuit(s)). Arrivee a partir de " + g.getHeureArrivee() + ".", "HOTEL_RESERVATION");
        }
        return x;
    }

    private ReservationHotel enregistrer(ReservationRequete r, String origine) {
        exigerDates(r.arrivee(), r.depart());
        if (r.arrivee().isBefore(aujourdhui())) {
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
        if (!"EN_COURS".equals(x.getStatut()) && r.arrivee().isBefore(aujourdhui()) && !r.arrivee().equals(x.getArrivee())) {
            throw new BusinessException("L'arrivee ne peut pas etre dans le passe");
        }
        exigerDates(r.arrivee(), r.depart());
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
        ReservationHotel x = charger(id);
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
        if (paye(x.getId()).signum() > 0) {
            throw new BusinessException("Des paiements sont enregistres : annulez-les (remboursement) d'abord, ou marquez un no-show"
                    + " pour garder l'acompte");
        }
        x.setStatut("ANNULEE");
        x.setMotifAnnulation(motif.trim());
        return x;
    }

    /** Client jamais venu : l'acompte verse est garde et devient le montant du sejour. */
    public ReservationHotel noShow(Long id) {
        ReservationHotel x = charger(id);
        if (!"CONFIRMEE".equals(x.getStatut()) || x.getArrivee().isAfter(aujourdhui())) {
            throw new BusinessException("Un no-show se marque a partir du jour d'arrivee, avant l'arrivee du client");
        }
        x.setStatut("NO_SHOW");
        // Les extras prevus ne seront jamais servis : ils sortent de la note.
        extras.findByReservationIdInAndStatut(List.of(x.getId()), "VALIDE").forEach(e -> e.setStatut("ANNULE"));
        x.setMontantNuits(paye(x.getId()));
        x.setMontantTaxe(BigDecimal.ZERO);
        x.setRemise(BigDecimal.ZERO);
        x.setMontantExtras(BigDecimal.ZERO);
        return x;
    }

    public record Arrivee(@NotBlank @Size(max = 40) String pieceType, @NotBlank @Size(max = 60) String pieceNumero,
                          @Size(max = 60) String nationalite, boolean forcer) {
    }

    public ReservationHotel arriver(Long id, Arrivee a) {
        ReservationHotel x = charger(id);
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

    public record ClientPresent(@NotNull @Valid ReservationRequete reservation, @NotNull @Valid Arrivee arrivee,
                                @Valid PaiementRequete paiement) {
    }

    /** Client sans reservation : chambre prise, arrivee et paiement eventuel d'un seul geste, ou rien du tout. */
    public ReservationHotel installer(ClientPresent c, String auteur) {
        ReservationHotel x = enregistrer(c.reservation(), "RECEPTION");
        arriver(x.getId(), c.arrivee());
        if (c.paiement() != null) {
            encaisser(x.getId(), c.paiement(), auteur);
        }
        return x;
    }

    /** Le client part avant ou apres la date prevue : le depart devient aujourd'hui et les nuits sont recalculees. */
    public ReservationHotel ajusterDepart(Long id) {
        ReservationHotel x = charger(id);
        if (!"EN_COURS".equals(x.getStatut())) {
            throw new BusinessException("Le client n'est pas en sejour");
        }
        LocalDate jour = aujourdhui();
        LocalDate depart = jour.isAfter(x.getArrivee()) ? jour : x.getArrivee().plusDays(1);
        if (depart.equals(x.getDepart())) {
            return x;
        }
        if (depart.isAfter(x.getDepart()) && reservations.chevauche(x.getChambreId(), x.getId(), x.getDepart(), depart)) {
            throw new BusinessException("La chambre est reservee apres le depart prevu : changez le client de chambre");
        }
        x.setDepart(depart);
        tarifer(x, types.findById(chambres.findById(x.getChambreId()).orElseThrow().getTypeId()).orElseThrow());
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
        Folio f = folio(x);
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

    // ------------------------------------------------------------- note du sejour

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
            int n = nuits(x);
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
                        rs.getTimestamp(3).toInstant().atZone(FUSEAU).toLocalDate(), rs.getBigDecimal(4)), args.toArray())
                .stream().collect(Collectors.groupingBy(VenteChambre::reservationId));
    }

    BigDecimal paye(Long reservationId) {
        return paiements.findByReservationIdInAndStatut(List.of(reservationId), "VALIDE").stream()
                .map(PaiementHotel::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static int nuits(ReservationHotel x) {
        return (int) ChronoUnit.DAYS.between(x.getArrivee(), x.getDepart());
    }

    // ------------------------------------------------------------- extras

    public record ExtraRequete(Long prestationId, @Size(max = 150) String libelle, @NotNull @Positive BigDecimal quantite,
                               @DecimalMin("0") BigDecimal prixUnitaire, LocalDate date, Long locationId) {
    }

    public ExtraSejour ajouterExtra(Long reservationId, ExtraRequete r, String auteur) {
        ReservationHotel x = charger(reservationId);
        if (!Set.of("CONFIRMEE", "EN_COURS").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        ExtraSejour e = new ExtraSejour();
        String libelle = ConfigurationHotelService.vide(r.libelle());
        BigDecimal prix = r.prixUnitaire();
        if (r.prestationId() != null) {
            Prestation p = prestations.findById(r.prestationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Prestation introuvable"));
            libelle = libelle == null ? p.getNom() : libelle;
            prix = prix == null ? p.getPrix() : prix;
        }
        if (r.locationId() != null) {
            if (!config.noteDeChambre()) {
                throw new BusinessException("Les vehicules se reglent a part (reglage de l'hotel)");
            }
            LocationFlotte loc = locationsFlotte().stream().filter(l -> l.id().equals(r.locationId())).findFirst()
                    .orElseThrow(() -> new BusinessException("Location introuvable ou deja mise sur une chambre"));
            libelle = libelle == null ? "Véhicule " + loc.immatriculation() + " — location " + loc.numero() : libelle;
            prix = prix == null ? loc.montantPropose() : prix;
            e.setLocationId(loc.id());
        }
        if (libelle == null || prix == null) {
            throw new BusinessException("Indiquez la prestation et son prix");
        }
        LocalDate date = r.date() == null ? aujourdhui() : r.date();
        e.setReservationId(x.getId());
        e.setDateExtra(date);
        e.setLibelle(libelle.length() > 150 ? libelle.substring(0, 150) : libelle);
        e.setQuantite(r.quantite());
        e.setPrixUnitaire(prix);
        e.setMontant(prix.multiply(r.quantite()).setScale(0, java.math.RoundingMode.HALF_UP));
        e.setAuteur(auteur);
        return extras.save(e);
    }

    public void annulerExtra(Long extraId) {
        ExtraSejour e = extras.findById(extraId).orElseThrow(() -> new ResourceNotFoundException("Extra introuvable"));
        ReservationHotel x = charger(e.getReservationId());
        if (!Set.of("CONFIRMEE", "EN_COURS").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        e.setStatut("ANNULE");
    }

    /** Location de la Flotte : montant propose = tarif x jours (journee), sinon le tarif. */
    public record LocationFlotte(Long id, String numero, String immatriculation, String vehicule, String client,
                                 LocalDate debut, LocalDate fin, String typeLocation, BigDecimal tarif,
                                 BigDecimal montantPropose) {
    }

    @Transactional(readOnly = true)
    public List<LocationFlotte> locationsFlotte() {
        Long e = ContexteEntreprise.exiger();
        if (!modules.estActif(e, ModuleApplicatif.GESTION_PARC)) {
            return List.of();
        }
        return jdbc.query("""
                select l.id, l.numero, c.immatriculation, trim(coalesce(c.marque,'') || ' ' || coalesce(c.modele,'')),
                       coalesce(k.raison_sociale, k.nom), l.date_debut, l.date_fin, l.type_location, l.tarif
                from location l join camion c on c.id = l.camion_id left join client k on k.id = l.client_id
                where l.entreprise_id = ? and l.statut not in ('ANNULEE', 'BROUILLON')
                  and l.date_debut > current_date - 60
                  and not exists (select 1 from htl_extra x where x.location_id = l.id and x.statut = 'VALIDE')
                order by l.date_debut desc limit 100
                """, (rs, i) -> {
            LocalDate debut = rs.getObject(6, LocalDate.class);
            LocalDate fin = rs.getObject(7, LocalDate.class);
            BigDecimal tarif = rs.getBigDecimal(9) == null ? BigDecimal.ZERO : rs.getBigDecimal(9);
            String type = rs.getString(8);
            BigDecimal propose = "JOURNALIERE".equals(type) && debut != null && fin != null
                    ? tarif.multiply(BigDecimal.valueOf(Math.max(1, ChronoUnit.DAYS.between(debut, fin) + 1))) : tarif;
            return new LocationFlotte(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                    debut, fin, type, tarif, propose);
        }, e);
    }

    // ------------------------------------------------------------- paiements

    public record PaiementRequete(@NotNull @Positive BigDecimal montant,
                                  @NotNull @Pattern(regexp = "ESPECES|MOBILE_MONEY|CARTE|VIREMENT|CHEQUE") String mode,
                                  @Size(max = 80) String reference, LocalDate datePaiement) {
    }

    public PaiementHotel encaisser(Long reservationId, PaiementRequete r, String auteur) {
        ReservationHotel x = reservations.findById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
        if (!Set.of("CONFIRMEE", "EN_COURS", "EN_ATTENTE_PAIEMENT").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        if ("EN_ATTENTE_PAIEMENT".equals(x.getStatut()) && x.getPaygateIdentifiant() != null) {
            // Le client peut encore valider sur son telephone : son paiement doit trouver la reservation telle quelle.
            throw new BusinessException("Paiement mobile money en cours pour cette reservation en ligne : attendez sa confirmation"
                    + " ou son expiration (2 h au plus)");
        }
        Folio f = folio(x);
        if (r.montant().compareTo(f.solde()) > 0) {
            throw new BusinessException("Le montant depasse le reste a payer (" + f.solde().toPlainString() + " F)");
        }
        LocalDate date = r.datePaiement() == null ? aujourdhui() : r.datePaiement();
        if (date.isAfter(aujourdhui())) {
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
        ReservationHotel x = charger(p.getReservationId());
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

    // ------------------------------------------------------------- vues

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
        Map<Long, Folio> f = folios(liste);
        Map<Long, Chambre> ch = chambres.findAll().stream().collect(Collectors.toMap(Chambre::getId, Function.identity()));
        Map<Long, String> ty = types.findAll().stream().collect(Collectors.toMap(TypeChambre::getId, TypeChambre::getNom));
        return liste.stream().map(x -> {
            Chambre c = ch.get(x.getChambreId());
            Folio o = f.get(x.getId());
            return new ReservationVue(x.getId(), x.getNumero(), x.getChambreId(), c.getNumero(), ty.get(c.getTypeId()),
                    x.getArrivee(), x.getDepart(), nuits(x), x.getAdultes(), x.getEnfants(), x.getClientNom(), x.getTelephone(),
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

    public ReservationHotel charger(Long id) {
        return reservations.findById(id).orElseThrow(() -> new ResourceNotFoundException("Reservation introuvable"));
    }

    // ------------------------------------------------------------- tableau de bord

    public record TableauBord(int chambres, int occupees, int arriveesAttendues, int departsAttendus, int enRetard,
                              int sales, int horsService, int tachesOuvertes, BigDecimal tauxOccupation,
                              BigDecimal nuitsVendues, BigDecimal chiffreHebergement, BigDecimal prixMoyen,
                              BigDecimal revpar, BigDecimal encaisse, BigDecimal soldesOuverts,
                              List<ReservationVue> arrivees, List<ReservationVue> departs,
                              int propres, List<PointJour> parJour, List<ParType> parType) {
    }

    /** Une nuit de la periode : chambres occupees, hebergement de la nuit et argent encaisse ce jour. */
    public record PointJour(LocalDate date, int occupees, BigDecimal hebergement, BigDecimal encaisse) {
    }

    public record ParType(String type, long nuits, BigDecimal chiffre) {
    }

    @Transactional(readOnly = true)
    public TableauBord tableauBord(LocalDate du, LocalDate au) {
        LocalDate jour = aujourdhui();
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
            int total = nuits(r);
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
        BigDecimal soldes = folios(enCours).values().stream().map(Folio::solde).reduce(BigDecimal.ZERO, BigDecimal::add);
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
                encaisse, soldes, vues(arrivees), vues(departs),
                (int) actives.stream().filter(c -> "PROPRE".equals(c.getEtat())).count(), parJour, parType);
    }
}
