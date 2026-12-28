package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Pointage des arrivees par l'employe, depuis son telephone ou sur la borne.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PointageService {

    public static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");
    /** Marge accordee a l'imprecision du GPS, au-dela du rayon du lieu. */
    private static final int MARGE_GPS_MAX = 30;

    private final EmployePresenceRepository employes;
    private final PointagePresenceRepository pointages;
    private final CongesService conges;
    private final SecuritePresence securite;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;

    public record PointageTelephone(String code, String pin, Double latitude, Double longitude, Double precision) {
    }

    public record PointageBorne(String pin) {
    }

    public enum Issue { ENREGISTRE, DEJA_POINTE }

    public record Resultat(Issue issue, String nom, String matricule, Instant arriveeLe, int retardMinutes,
                           boolean apresLimite, String lieu, String message) {
    }

    /** Ce que le telephone affiche apres le scan : le lieu, et si le code est encore valable. */
    public record Accueil(String lieu, String entreprise, boolean codeValide, boolean positionExigee) {
    }

    @Transactional(readOnly = true)
    public Accueil accueil(LieuPresence lieu, String code, String entreprise, String appareil) {
        // Chaque appareil ne teste qu'un nombre limite de codes : deviner le code du moment est impraticable.
        limiteur.exiger("qr:" + appareil, 30, java.time.Duration.ofMinutes(10),
                "Trop de codes QR verifies depuis cet appareil : rescannez la borne dans quelques minutes");
        return new Accueil(lieu.getNom(), entreprise, securite.codeValide(lieu.getSecretQr(), code), true);
    }

    /** Pointage depuis le telephone : code QR encore valable, telephone dans le rayon du lieu, puis PIN. */
    public Resultat pointerTelephone(LieuPresence lieu, PointageTelephone d, String appareil) {
        if (!lieu.isActif()) {
            throw new BusinessException("Ce lieu n'accepte plus de pointage");
        }
        exigerCode(lieu, d.code(), appareil);
        if (!lieu.aPosition()) {
            throw new BusinessException("La position de ce lieu n'est pas encore enregistree : pointez sur la borne ou prevenez le gerant");
        }
        if (d.latitude() == null || d.longitude() == null) {
            throw new BusinessException("Autorisez la localisation de votre telephone pour pointer");
        }
        // NaN ou infini rendraient la distance nulle : une position hors des bornes terrestres est refusee.
        if (!Double.isFinite(d.latitude()) || !Double.isFinite(d.longitude())
                || Math.abs(d.latitude()) > 90 || Math.abs(d.longitude()) > 180
                || (d.precision() != null && (!Double.isFinite(d.precision()) || d.precision() < 0))) {
            throw new BusinessException("Position du telephone invalide : reactivez la localisation et reessayez");
        }
        int distance = (int) Math.round(distanceMetres(lieu.getLatitude(), lieu.getLongitude(), d.latitude(), d.longitude()));
        int precision = d.precision() == null ? 0 : (int) Math.round(d.precision());
        if (distance > lieu.getRayonMetres() + Math.min(precision, MARGE_GPS_MAX)) {
            // Pas de distance exacte dans la reponse : elle permettrait de situer le lieu par essais.
            throw new BusinessException("Vous etes hors du perimetre de " + lieu.getNom()
                    + " : approchez-vous du lieu pour pointer");
        }
        return pointer(lieu, d.pin(), PointagePresence.Mode.TELEPHONE, distance, precision, appareil);
    }

    /** Pointage sur la borne du lieu : la tablette ne bouge pas, seul le PIN est demande. */
    public Resultat pointerBorne(BornePresence borne, PointageBorne d) {
        String appareil = "borne:" + borne.getId();
        if (!borne.getLieu().isActif()) {
            throw new BusinessException("Ce lieu n'accepte plus de pointage");
        }
        return pointer(borne.getLieu(), d.pin(), PointagePresence.Mode.BORNE, null, null, appareil);
    }

    private Resultat pointer(LieuPresence lieu, String pin, PointagePresence.Mode mode, Integer distance,
                             Integer precision, String appareil) {
        EmployePresence e = reconnaitre(pin, appareil);
        if (!e.getLieux().isEmpty() && e.getLieux().stream().noneMatch(l -> l.getId().equals(lieu.getId()))) {
            throw new BusinessException(e.nomComplet() + ", vous n'etes pas rattache a " + lieu.getNom());
        }
        Instant maintenant = Instant.now();
        LocalDate jour = LocalDate.ofInstant(maintenant, FUSEAU);
        CalendrierPresence calendrier = conges.calendrier(jour, jour);
        var deja = pointages.findByEmployeIdAndJour(e.getId(), jour);
        if (deja.isPresent()) {
            PointagePresence p = deja.get();
            return new Resultat(Issue.DEJA_POINTE, e.nomComplet(), e.getMatricule(), p.getArriveeLe(),
                    calendrier.retard(e.getId(), p), calendrier.apresLimite(e.getId(), p), p.getLieu() == null ? null : p.getLieu().getNom(),
                    "Deja pointe aujourd'hui a " + heure(p.getArriveeLe()));
        }
        PointagePresence p = new PointagePresence();
        p.setEmploye(e);
        p.setJour(jour);
        p.setArriveeLe(maintenant);
        p.setLieu(lieu);
        p.setMode(mode);
        p.setDistanceMetres(distance);
        p.setPrecisionMetres(precision);
        calculerRetard(p, calendrier.reglage());
        pointages.saveAndFlush(p);
        int retard = calendrier.retard(e.getId(), p);
        String message = retard > 0
                ? "Arrivee enregistree a " + heure(maintenant) + " · retard " + duree(retard)
                : "Arrivee enregistree a " + heure(maintenant) + " · a l'heure";
        return new Resultat(Issue.ENREGISTRE, e.nomComplet(), e.getMatricule(), maintenant, retard,
                calendrier.apresLimite(e.getId(), p), lieu.getNom(), message);
    }

    /** Retard compte depuis l'heure prevue, des que la tolerance est depassee ; rien un jour non travaille. */
    static void calculerRetard(PointagePresence p, ReglagePresence reglage) {
        LocalTime arrivee = LocalTime.ofInstant(p.getArriveeLe(), FUSEAU);
        if (!reglage.travaille(p.getJour().getDayOfWeek())) {
            p.setRetardMinutes(0);
            p.setApresLimite(false);
            return;
        }
        long minutes = Duration.between(reglage.getHeureArrivee(), arrivee).toMinutes();
        p.setRetardMinutes(minutes > reglage.getToleranceMinutes() ? (int) minutes : 0);
        p.setApresLimite(arrivee.isAfter(reglage.getHeureLimite()));
    }

    EmployePresence reconnaitre(String pin, String appareil) {
        if (!SecuritePresence.pinValide(pin)) {
            throw new BusinessException("Tapez votre PIN a 6 chiffres");
        }
        long essai = securite.reserverEssai(appareil);
        Long entreprise = ContexteEntreprise.exiger();
        long essaiEntreprise = securite.reserverEssaiEntreprise(entreprise);
        EmployePresence e = employes.findByPinEmpreinte(securite.empreintePin(entreprise, pin))
                .filter(EmployePresence::isActif).orElse(null);
        if (e == null) {
            throw new BusinessException("PIN inconnu : verifiez votre code");
        }
        securite.reussi(appareil, essai);
        securite.reussi("entreprise:" + entreprise, essaiEntreprise);
        return e;
    }

    /** Code QR du moment : un code faux compte comme un essai de l'appareil (pas de devinette a volonte). */
    void exigerCode(LieuPresence lieu, String code, String appareil) {
        long essai = securite.reserverEssaiCode(appareil);
        if (!securite.codeValide(lieu.getSecretQr(), code)) {
            throw new BusinessException("Ce code QR a expire : scannez celui affiche en ce moment sur la borne");
        }
        securite.reussi("code:" + appareil, essai);
    }

    /** Distance en metres entre deux points GPS (formule de haversine). */
    static double distanceMetres(double lat1, double lon1, double lat2, double lon2) {
        double rayonTerre = 6_371_000;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * rayonTerre * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    static String duree(int minutes) {
        return minutes < 60 ? minutes + " min" : (minutes / 60) + " h " + String.format("%02d", minutes % 60);
    }

    private static String heure(Instant instant) {
        return LocalTime.ofInstant(instant, FUSEAU).withSecond(0).withNano(0).toString().replace(':', 'h');
    }
}
