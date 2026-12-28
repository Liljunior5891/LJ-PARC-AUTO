package tg.parcauto.api.plateforme.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Derniers messages envoyes par la plateforme, toutes entreprises confondues.
 */
@Service
@RequiredArgsConstructor
public class ConsultationMessagesService {

    private final JdbcTemplate jdbc;

    public record Ligne(Long id, Long entrepriseId, String entrepriseNom, String canal, String destinataire,
                        String sujet, String texte, String motif, String statut, String fournisseur, int tentatives,
                        String erreur, Instant creeLe, Instant envoyeLe) {
    }

    public List<Ligne> lister(String canal, String statut, Long entrepriseId, int limite) {
        StringBuilder sql = new StringBuilder("""
                select n.id, n.entreprise_id, e.nom, n.canal, n.destinataire, n.sujet, n.texte, n.motif, n.statut,
                       n.fournisseur, n.tentatives, n.erreur, n.cree_le, n.envoye_le
                from notification_envoi n left join entreprise e on e.id = n.entreprise_id
                where 1 = 1
                """);
        List<Object> parametres = new ArrayList<>();
        if (canal != null && canal.matches("^(EMAIL|SMS|WHATSAPP)$")) {
            sql.append(" and n.canal = ?");
            parametres.add(canal);
        }
        if (statut != null && statut.matches("^(EN_ATTENTE|ENVOYE|SIMULE|ECHEC|ABANDONNE)$")) {
            sql.append(" and n.statut = ?");
            parametres.add(statut);
        }
        if (entrepriseId != null) {
            sql.append(" and n.entreprise_id = ?");
            parametres.add(entrepriseId);
        }
        sql.append(" order by n.id desc limit ?");
        parametres.add(Math.max(1, Math.min(limite, 500)));
        return jdbc.query(sql.toString(), (rs, i) -> new Ligne(rs.getLong(1),
                (Long) rs.getObject(2, Long.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getInt(11),
                rs.getString(12), instant(rs.getTimestamp(13)), instant(rs.getTimestamp(14))), parametres.toArray());
    }

    private static Instant instant(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
