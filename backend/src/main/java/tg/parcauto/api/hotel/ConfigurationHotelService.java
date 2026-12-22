package tg.parcauto.api.hotel;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reglages, types de chambre, saisons, chambres et prestations de l'hotel. */
@Service
@RequiredArgsConstructor
@Transactional
public class ConfigurationHotelService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom HASARD = new SecureRandom();

    private final ReglageHotelRepository reglages;
    private final TypeChambreRepository types;
    private final SaisonRepository saisons;
    private final ChambreRepository chambres;
    private final PrestationRepository prestations;
    private final JdbcTemplate jdbc;
    private final PayGateClient payGate;

    // ------------------------------------------------------------- reglages

    public record Reglages(@NotNull @Pattern(regexp = "NOTE_CHAMBRE|SEPARE") String modeExtras,
                           @NotNull LocalTime heureArrivee, @NotNull LocalTime heureDepart,
                           @NotNull @DecimalMin("0") BigDecimal taxeSejour,
                           boolean reservationEnLigne,
                           @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal acomptePourcent,
                           boolean paiementArrivee,
                           @Size(max = 1000) String descriptionPublique,
                           @Size(max = 30) String telephonePublic,
                           boolean notifierClients,
                           /** Lecture seule : code de la page de reservation et paiement en ligne disponible. */
                           String codePublic, boolean paiementEnLigne) {
    }

    public ReglageHotel reglage() {
        return reglages.findFirstByOrderByIdAsc().orElseGet(() -> reglages.save(new ReglageHotel()));
    }

    public boolean noteDeChambre() {
        return reglages.findFirstByOrderByIdAsc().map(r -> "NOTE_CHAMBRE".equals(r.getModeExtras())).orElse(true);
    }

    public Reglages lire() {
        ReglageHotel r = reglage();
        return new Reglages(r.getModeExtras(), r.getHeureArrivee(), r.getHeureDepart(), r.getTaxeSejour(),
                r.isReservationEnLigne(), r.getAcomptePourcent(), r.isPaiementArrivee(), r.getDescriptionPublique(),
                r.getTelephonePublic(), r.isNotifierClients(), r.getCodePublic(), payGate.actif());
    }

    public Reglages modifier(Reglages n) {
        if (n.reservationEnLigne() && !n.paiementArrivee() && (n.acomptePourcent().signum() == 0 || !payGate.actif())) {
            throw new BusinessException("En ligne, le client doit pouvoir payer a l'arrivee ou verser un acompte par mobile money");
        }
        ReglageHotel r = reglage();
        r.setModeExtras(n.modeExtras());
        r.setHeureArrivee(n.heureArrivee());
        r.setHeureDepart(n.heureDepart());
        r.setTaxeSejour(n.taxeSejour());
        r.setReservationEnLigne(n.reservationEnLigne());
        r.setAcomptePourcent(n.acomptePourcent());
        r.setPaiementArrivee(n.paiementArrivee());
        r.setDescriptionPublique(vide(n.descriptionPublique()));
        r.setTelephonePublic(vide(n.telephonePublic()));
        r.setNotifierClients(n.notifierClients());
        if (n.reservationEnLigne() && r.getCodePublic() == null) {
            r.setCodePublic(nouveauCode());
        }
        return lire();
    }

    /** Code unique sur toute la plateforme : il designe l'hotel dans l'adresse publique. */
    private String nouveauCode() {
        for (int essai = 0; essai < 20; essai++) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                b.append(ALPHABET.charAt(HASARD.nextInt(ALPHABET.length())));
            }
            Integer n = jdbc.queryForObject("select count(*) from htl_reglage where code_public = ?", Integer.class, b.toString());
            if (n == null || n == 0) {
                return b.toString();
            }
        }
        throw new BusinessException("Code public introuvable : reessayez");
    }

    // ------------------------------------------------------------- types et saisons

    public record TypeRequete(@NotBlank @Size(max = 80) String nom, @Size(max = 500) String description,
                              @Min(1) @Max(20) int capacite, @NotNull @DecimalMin("0") BigDecimal prixNuit,
                              @DecimalMin("0") BigDecimal prixWeekend, boolean actif) {
    }

    public record TypeVue(Long id, String nom, String description, int capacite, BigDecimal prixNuit,
                          BigDecimal prixWeekend, boolean actif, long chambres) {
    }

    @Transactional(readOnly = true)
    public List<TypeVue> types() {
        Map<Long, Long> parType = chambres.findAll().stream().filter(Chambre::isActif)
                .collect(Collectors.groupingBy(Chambre::getTypeId, Collectors.counting()));
        return types.findAllByOrderByPrixNuitAscNomAsc().stream().map(t -> new TypeVue(t.getId(), t.getNom(),
                t.getDescription(), t.getCapacite(), t.getPrixNuit(), t.getPrixWeekend(), t.isActif(),
                parType.getOrDefault(t.getId(), 0L))).toList();
    }

    public TypeVue enregistrerType(Long id, TypeRequete r) {
        TypeChambre t = id == null ? new TypeChambre() : type(id);
        t.setNom(r.nom().trim());
        t.setDescription(vide(r.description()));
        t.setCapacite(r.capacite());
        t.setPrixNuit(r.prixNuit());
        t.setPrixWeekend(r.prixWeekend());
        t.setActif(r.actif());
        types.save(t);
        return types().stream().filter(x -> x.id().equals(t.getId())).findFirst().orElseThrow();
    }

    public void supprimerType(Long id) {
        TypeChambre t = type(id);
        if (chambres.findAll().stream().anyMatch(c -> c.getTypeId().equals(id))) {
            throw new BusinessException("Des chambres sont de ce type : desactivez-le plutot");
        }
        saisons.findAllByOrderByDebutDesc().stream().filter(s -> id.equals(s.getTypeId())).forEach(saisons::delete);
        types.delete(t);
    }

    public TypeChambre type(Long id) {
        return types.findById(id).orElseThrow(() -> new ResourceNotFoundException("Type de chambre introuvable"));
    }

    public record SaisonRequete(@NotBlank @Size(max = 80) String nom, @NotNull LocalDate debut, @NotNull LocalDate fin,
                                Long typeId, @NotNull @DecimalMin("0") BigDecimal prixNuit) {
    }

    public record SaisonVue(Long id, String nom, LocalDate debut, LocalDate fin, Long typeId, String typeNom,
                            BigDecimal prixNuit) {
    }

    @Transactional(readOnly = true)
    public List<SaisonVue> saisons() {
        Map<Long, String> noms = types.findAll().stream().collect(Collectors.toMap(TypeChambre::getId, TypeChambre::getNom));
        return saisons.findAllByOrderByDebutDesc().stream().map(s -> new SaisonVue(s.getId(), s.getNom(), s.getDebut(),
                s.getFin(), s.getTypeId(), s.getTypeId() == null ? null : noms.get(s.getTypeId()), s.getPrixNuit())).toList();
    }

    public void enregistrerSaison(Long id, SaisonRequete r) {
        if (r.fin().isBefore(r.debut())) {
            throw new BusinessException("La fin de la saison precede son debut");
        }
        if (r.typeId() != null) {
            type(r.typeId());
        }
        Saison s = id == null ? new Saison()
                : saisons.findById(id).orElseThrow(() -> new ResourceNotFoundException("Saison introuvable"));
        s.setNom(r.nom().trim());
        s.setDebut(r.debut());
        s.setFin(r.fin());
        s.setTypeId(r.typeId());
        s.setPrixNuit(r.prixNuit());
        saisons.save(s);
    }

    public void supprimerSaison(Long id) {
        saisons.deleteById(id);
    }

    // ------------------------------------------------------------- chambres

    public record ChambreRequete(@NotBlank @Size(max = 20) String numero, @NotNull Long typeId,
                                 @Size(max = 20) String etage, @Size(max = 255) String note, boolean actif) {
    }

    public record ChambreVue(Long id, String numero, Long typeId, String typeNom, String etage, String etat,
                             String note, boolean actif) {
    }

    @Transactional(readOnly = true)
    public List<ChambreVue> chambres() {
        Map<Long, TypeChambre> t = types.findAll().stream().collect(Collectors.toMap(TypeChambre::getId, Function.identity()));
        return chambres.findAllByOrderByNumeroAsc().stream().map(c -> vue(c, t.get(c.getTypeId()))).toList();
    }

    public static ChambreVue vue(Chambre c, TypeChambre t) {
        return new ChambreVue(c.getId(), c.getNumero(), c.getTypeId(), t == null ? null : t.getNom(), c.getEtage(),
                c.getEtat(), c.getNote(), c.isActif());
    }

    public ChambreVue enregistrerChambre(Long id, ChambreRequete r) {
        Chambre c = id == null ? new Chambre() : chambre(id);
        String numero = r.numero().trim();
        if ((id == null || !numero.equalsIgnoreCase(c.getNumero())) && chambres.existsByNumeroIgnoreCase(numero)) {
            throw new BusinessException("La chambre " + numero + " existe deja");
        }
        TypeChambre t = type(r.typeId());
        c.setNumero(numero);
        c.setTypeId(t.getId());
        c.setEtage(vide(r.etage()));
        c.setNote(vide(r.note()));
        c.setActif(r.actif());
        return vue(chambres.save(c), t);
    }

    public Chambre chambre(Long id) {
        return chambres.findById(id).orElseThrow(() -> new ResourceNotFoundException("Chambre introuvable"));
    }

    // ------------------------------------------------------------- prestations

    public record PrestationRequete(@NotBlank @Size(max = 100) String nom, @NotNull @DecimalMin("0") BigDecimal prix,
                                    boolean actif) {
    }

    @Transactional(readOnly = true)
    public List<Prestation> prestations() {
        return prestations.findAllByOrderByNomAsc();
    }

    public Prestation enregistrerPrestation(Long id, PrestationRequete r) {
        Prestation p = id == null ? new Prestation()
                : prestations.findById(id).orElseThrow(() -> new ResourceNotFoundException("Prestation introuvable"));
        p.setNom(r.nom().trim());
        p.setPrix(r.prix());
        p.setActif(r.actif());
        return prestations.save(p);
    }

    static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
