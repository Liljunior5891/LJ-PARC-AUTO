package tg.parcauto.api.examen.concours;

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
 * Deroule l'inscription payante : la base est ecrite dans des transactions courtes,
 * les appels a PayGate se font entre elles (pas de connexion tenue pendant l'attente).
 * Le paiement est confirme par l'etat redemande a PayGate : a la visite du candidat,
 * au rappel de PayGate et par une verification periodique.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InscriptionConcours {

    private final ConcoursService service;
    private final PayGateClient payGate;
    private final LimiteurRequetes limiteur;
    private final JdbcTemplate jdbc;

    public ConcoursService.Suivi inscrire(Long etablissementId, Long examenId, ConcoursService.Demande d, String adresse) {
        limiteur.exiger("concours-inscription:" + adresse, 30, Duration.ofMinutes(10),
                "Trop d'inscriptions depuis cet appareil : patientez");
        ConcoursService.Preparee p = service.preparer(etablissementId, examenId, d);
        if (!p.gratuite()) {
            PayGateClient.Demande reponse;
            try {
                reponse = payGate.demanderPaiement(p.telephonePaiement(), p.montant(), p.identifiant(), p.reseau(),
                        p.description());
            } catch (PayGateClient.SansReponse e) {
                // La demande a pu partir quand meme : l'inscription reste en attente, la verification periodique tranche.
                reponse = new PayGateClient.Demande(PayGateClient.DEMANDE_ENREGISTREE, null);
            } catch (BusinessException e) {
                service.demandeRefusee(p.id());
                throw e;
            }
            if (reponse.statut() != PayGateClient.DEMANDE_ENREGISTREE) {
                service.demandeRefusee(p.id());
                throw new BusinessException(reponse.statut() == 4
                        ? "Numero ou reseau refuse par PayGate : verifiez-les"
                        : "Demande de paiement refusee par PayGate : reessayez plus tard");
            }
            service.demandeEnvoyee(p.id(), reponse.txReference());
        }
        ConcoursService.Suivi s = suivi(etablissementId, p.jeton());
        return new ConcoursService.Suivi(p.jeton(), s.statut(), s.concours(), s.montant(), s.message(),
                s.codeEtablissement(), s.matricule(), s.motDePasse(), s.debut(), s.fin());
    }

    /** Page de suivi : un paiement en attente est d'abord reverifie aupres de PayGate. */
    public ConcoursService.Suivi suivi(Long etablissementId, String jeton) {
        Inscription i = service.parJeton(jeton);
        if (i.getStatut() == StatutInscription.EN_ATTENTE && i.getPaygateIdentifiant() != null && payGate.actif()) {
            try {
                limiteur.exiger("concours-verif:" + i.getId(), 40, Duration.ofMinutes(5), "Verification trop frequente");
                service.appliquer(i.getPaygateIdentifiant(), payGate.etat(i.getPaygateIdentifiant()));
            } catch (RuntimeException e) {
                log.debug("Verification PayGate {} reportee : {}", i.getPaygateIdentifiant(), e.getMessage());
            }
        }
        return service.suivi(etablissementId, jeton);
    }

    /** Rappel de PayGate (identifiant CON...) : l'entreprise est retrouvee, puis l'etat redemande. */
    public void rappel(String identifiant) {
        if (identifiant == null || !identifiant.matches("^CON[0-9A-F]{24}$")) {
            return;
        }
        List<Long> entreprises = jdbc.queryForList(
                "select entreprise_id from exa_inscription where paygate_identifiant = ? and statut <> 'PAYEE'",
                Long.class, identifiant);
        if (!entreprises.isEmpty()) {
            appliquer(entreprises.get(0), identifiant);
        }
    }

    /** Filet de securite : les inscriptions en attente depuis moins de 3 jours sont reverifiees. */
    @Scheduled(fixedDelay = 120_000, initialDelay = 90_000)
    public void verifierEnAttente() {
        if (!payGate.actif()) {
            return;
        }
        List<Map<String, Object>> enAttente = jdbc.queryForList("""
                select id, entreprise_id, paygate_identifiant,
                       tx_reference is null and cree_le < now() - interval '2 hours' as sans_trace
                from exa_inscription
                where statut = 'EN_ATTENTE' and paygate_identifiant is not null and cree_le > now() - interval '3 days'
                """);
        for (Map<String, Object> l : enAttente) {
            Long entreprise = ((Number) l.get("entreprise_id")).longValue();
            boolean repondu = appliquer(entreprise, (String) l.get("paygate_identifiant"));
            if (repondu && Boolean.TRUE.equals(l.get("sans_trace"))) {
                // Demande jamais arrivee chez PayGate : la place est rendue.
                ContexteEntreprise.pourEntreprise(entreprise, () -> {
                    service.demandeRefusee(((Number) l.get("id")).longValue());
                    return null;
                });
            }
        }
    }

    /** Vrai si PayGate a repondu. */
    private boolean appliquer(Long entrepriseId, String identifiant) {
        try {
            PayGateClient.Etat etat = payGate.etat(identifiant);
            ContexteEntreprise.definir(entrepriseId);
            service.appliquer(identifiant, etat);
            return true;
        } catch (RuntimeException e) {
            log.warn("Verification PayGate {} impossible : {}", identifiant, e.getMessage());
            return false;
        } finally {
            ContexteEntreprise.effacer();
        }
    }
}
