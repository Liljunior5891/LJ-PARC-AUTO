package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.List;

/**
 * Remet d'office les copies dont la fin prevue est depassee depuis plus de
 * {@link RemiseCopieService#DELAI_SYNCHRONISATION} : l'eleve a ferme son appareil
 * sans remettre, ou ne l'a jamais reconnecte. Les reponses deja recues sont corrigees.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemiseDOffice {

    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactions;
    private final RemiseCopieService remises;

    @Scheduled(fixedDelay = 60_000, initialDelay = 120_000)
    public void remettre() {
        List<long[]> perimees = jdbc.query("""
                select id, entreprise_id from exa_copie
                where statut <> 'REMISE' and fin_prevue < now() - make_interval(mins => ?)
                order by fin_prevue limit 500
                """, (rs, i) -> new long[]{rs.getLong(1), rs.getLong(2)},
                (int) RemiseCopieService.DELAI_SYNCHRONISATION.toMinutes());
        TransactionTemplate tx = new TransactionTemplate(transactions);
        for (long[] c : perimees) {
            try {
                ContexteEntreprise.definir(c[1]);
                tx.executeWithoutResult(s -> remises.remettreDOffice(c[0]));
            } catch (RuntimeException e) {
                log.warn("Remise d'office de la copie {} impossible : {}", c[0], e.getMessage());
            } finally {
                ContexteEntreprise.effacer();
            }
        }
    }
}
