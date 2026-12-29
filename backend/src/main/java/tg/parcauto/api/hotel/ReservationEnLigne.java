package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Deroule la reservation en ligne : enregistrement, puis demande d'acompte PayGate
 * hors transaction. Le paiement est confirme par l'etat redemande a PayGate : a la
 * visite du suivi, au rappel (identifiant HTL...) et par une verification periodique.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationEnLigne {

    private final EnLigneHotelService service;
    private final PayGateClient payGate;
    private final LimiteurRequetes limiteur;
    private final JdbcTemplate jdbc;

    public EnLigneHotelService.Suivi reserver(EnLigneHotelService.Demande d, String adresse) {
        limiteur.exiger("hotel-reservation:" + adresse, 20, Duration.ofMinutes(10),
                "Trop de reservations depuis cet appareil : patientez");
        EnLigneHotelService.Preparee p = service.preparer(d);
        if (p.identifiant() != null) {
            try {
                PayGateClient.Demande reponse = payGate.demanderPaiement(p.telephonePaiement(), p.acompte(), p.identifiant(), p.reseau(),
                        p.description());
                if (reponse.statut() != PayGateClient.DEMANDE_ENREGISTREE) {
                    throw new BusinessException(reponse.statut() == 4
                            ? "Numero ou reseau refuse par PayGate : verifiez-les"
                            : "Demande de paiement refusee par PayGate : reessayez plus tard");
                }
            } catch (PayGateClient.SansReponse e) {
                // La demande a pu partir quand meme : la chambre reste tenue, la verification periodique tranche.
                log.warn("Acompte {} : PayGate n'a pas repondu a la demande", p.identifiant());
            } catch (BusinessException e) {
                service.demandeRefusee(p.id());
                throw e;
            }
        }
        return service.suivi(p.jeton());
    }

    /** Suivi : un acompte en attente est d'abord reverifie aupres de PayGate. */
    public EnLigneHotelService.Suivi suivi(String jeton) {
        ReservationHotel x = service.parJeton(jeton);
        if ("EN_ATTENTE_PAIEMENT".equals(x.getStatut()) && x.getPaygateIdentifiant() != null && payGate.actif()) {
            try {
                limiteur.exiger("hotel-verif:" + x.getId(), 40, Duration.ofMinutes(5), "Verification trop frequente");
                service.appliquer(x.getPaygateIdentifiant(), payGate.etat(x.getPaygateIdentifiant()));
            } catch (RuntimeException e) {
                log.debug("Verification PayGate {} reportee : {}", x.getPaygateIdentifiant(), e.getMessage());
            }
        }
        return service.suivi(jeton);
    }

    /** Rappel de PayGate (identifiant HTL...). */
    public void rappel(String identifiant) {
        if (identifiant == null || !identifiant.matches("^HTL[0-9A-F]{24}$")) {
            return;
        }
        List<Long> entreprises = jdbc.queryForList(
                "select entreprise_id from htl_reservation where paygate_identifiant = ? and acompte_paye_le is null"
                        + " and not a_rembourser",
                Long.class, identifiant);
        if (!entreprises.isEmpty()) {
            appliquer(entreprises.get(0), identifiant);
        }
    }

    /**
     * Filet de securite : acomptes en attente reverifies ; sans paiement apres deux heures, la chambre est rendue,
     * et l'acompte reste verifie trois jours.
     */
    @Scheduled(fixedDelay = 120_000, initialDelay = 100_000)
    public void verifierEnAttente() {
        List<Map<String, Object>> enAttente = jdbc.queryForList("""
                select id, entreprise_id, paygate_identifiant, cree_le < now() - interval '2 hours' as expiree
                from htl_reservation where paygate_identifiant is not null and acompte_paye_le is null and not a_rembourser
                and (statut = 'EN_ATTENTE_PAIEMENT'
                     or (statut = 'ANNULEE' and motif_annulation = ? and cree_le > now() - interval '3 days'))
                """, EnLigneHotelService.SANS_NOUVELLE);
        for (Map<String, Object> l : enAttente) {
            Long entreprise = ((Number) l.get("entreprise_id")).longValue();
            if (payGate.actif()) {
                appliquer(entreprise, (String) l.get("paygate_identifiant"));
            }
            if (Boolean.TRUE.equals(l.get("expiree"))) {
                try {
                    ContexteEntreprise.definir(entreprise);
                    service.liberer(((Number) l.get("id")).longValue());
                } finally {
                    ContexteEntreprise.effacer();
                }
            }
        }
    }

    private void appliquer(Long entrepriseId, String identifiant) {
        try {
            PayGateClient.Etat etat = payGate.etat(identifiant);
            ContexteEntreprise.definir(entrepriseId);
            service.appliquer(identifiant, etat);
        } catch (RuntimeException e) {
            log.warn("Verification PayGate {} impossible : {}", identifiant, e.getMessage());
        } finally {
            ContexteEntreprise.effacer();
        }
    }
}
