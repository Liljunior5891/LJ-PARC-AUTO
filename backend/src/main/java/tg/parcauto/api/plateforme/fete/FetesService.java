package tg.parcauto.api.plateforme.fete;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.audit.EcritureJournal;
import tg.parcauto.api.common.audit.JournalActiviteService;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Decor de fete : quelle fete habille la plateforme aujourd'hui, et ses reglages par le super-administrateur. */
@Service
@RequiredArgsConstructor
public class FetesService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final JdbcTemplate jdbc;
    private final JournalActiviteService journal;

    /** Fete en cours, lue par tous les navigateurs. */
    public record FeteDuJour(Fete code, String souhait) {
    }

    public record Vue(Fete code, String libelle, String souhait, boolean lunaire, boolean active, int decalage,
                      LocalDate debut, LocalDate fin, boolean enCours) {
    }

    public record Reglage(boolean active, int decalage) {
        private static final Reglage DEFAUT = new Reglage(true, 0);
    }

    /** Null hors periode de fete. */
    @Transactional(readOnly = true)
    public FeteDuJour duJour() {
        return duJour(LocalDate.now(FUSEAU), reglages());
    }

    /** Quand deux fetes se croisent (8 mars pendant le Ramadan), la plus courte passe devant. */
    static FeteDuJour duJour(LocalDate jour, Map<Fete, Reglage> reglages) {
        return Arrays.stream(Fete.values())
                .map(f -> vue(f, reglages.getOrDefault(f, Reglage.DEFAUT), jour))
                .filter(v -> v.active() && v.enCours())
                .min(Comparator.comparingLong(v -> new Fete.Periode(v.debut(), v.fin()).jours()))
                .map(v -> new FeteDuJour(v.code(), v.souhait()))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<Vue> liste() {
        LocalDate jour = LocalDate.now(FUSEAU);
        Map<Fete, Reglage> reglages = reglages();
        return Arrays.stream(Fete.values())
                .map(f -> vue(f, reglages.getOrDefault(f, Reglage.DEFAUT), jour))
                .sorted(Comparator.comparing(Vue::debut))
                .toList();
    }

    @Transactional
    public List<Vue> regler(Fete fete, Reglage r) {
        if (r.decalage() != 0 && !fete.lunaire()) {
            throw new BusinessException("Seules les fêtes musulmanes peuvent être décalées");
        }
        if (Math.abs(r.decalage()) > 3) {
            throw new BusinessException("Le décalage ne peut pas dépasser 3 jours");
        }
        Reglage avant = reglages().getOrDefault(fete, Reglage.DEFAUT);
        jdbc.update("""
                insert into plateforme_fete (code, active, decalage, modifie_le, modifie_par) values (?, ?, ?, now(), ?)
                on conflict (code) do update set active = excluded.active, decalage = excluded.decalage,
                    modifie_le = excluded.modifie_le, modifie_par = excluded.modifie_par
                """, fete.name(), r.active(), r.decalage(), EcritureJournal.contexte().auteurNom());
        if (!avant.equals(r)) {
            journal.plateforme("MODIFICATION", "DecorFete", fete.libelle(), null,
                    "Décor de fête « " + fete.libelle() + " » modifié", enTextes(avant), enTextes(r));
        }
        return liste();
    }

    private static Vue vue(Fete f, Reglage r, LocalDate jour) {
        Fete.Periode p = f.periode(jour, r.decalage());
        return new Vue(f, f.libelle(), f.souhait(p), f.lunaire(), r.active(), r.decalage(), p.debut(), p.fin(), p.contient(jour));
    }

    private Map<Fete, Reglage> reglages() {
        Map<Fete, Reglage> m = new HashMap<>();
        jdbc.query("select code, active, decalage from plateforme_fete",
                rs -> { m.put(Fete.valueOf(rs.getString(1)), new Reglage(rs.getBoolean(2), rs.getInt(3))); });
        return m;
    }

    private static Map<String, String> enTextes(Reglage r) {
        return Map.of("active", String.valueOf(r.active()), "decalage", String.valueOf(r.decalage()));
    }
}
