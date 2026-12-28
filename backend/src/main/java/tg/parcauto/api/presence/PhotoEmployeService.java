package tg.parcauto.api.presence;

import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ImageSure;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.Base64;

/**
 * Photo de l'employe, reduite avant d'etre gardee.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PhotoEmployeService {

    private static final int COTE_PHOTO = 240;
    private static final String PREFIXE_PHOTO = "data:image/png;base64,";

    private final JdbcTemplate jdbc;
    private final EmployePresenceService employesPresence;
    private final PerimetrePresenceService perimetrePresence;

    /** Photo d'identite : data URL, ou nulle sans photo. */
    public record Photo(@Size(max = 3_000_000) String photo) {
    }

    @Transactional(readOnly = true)
    public Photo photo(Long id, UtilisateurPrincipal p) {
        perimetrePresence.exigerVisible(employesPresence.chargerEmploye(id), perimetrePresence.perimetre(p));
        return new Photo(jdbc.queryForList("select photo from pres_employe_photo where employe_id = ?", String.class, id)
                .stream().findFirst().map(x -> PREFIXE_PHOTO + x).orElse(null));
    }

    /** Remplace la photo, ou la retire si elle est nulle ; l'image est controlee, reduite et re-encodee. */
    public Photo enregistrerPhoto(Long id, Photo r, UtilisateurPrincipal p) {
        EmployePresence e = employesPresence.chargerEmploye(id);
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        if (vide(r.photo()) == null) {
            jdbc.update("delete from pres_employe_photo where employe_id = ?", id);
            return new Photo(null);
        }
        byte[] octets;
        try {
            octets = Base64.getDecoder().decode(r.photo().substring(r.photo().indexOf(',') + 1));
        } catch (IllegalArgumentException x) {
            throw new BusinessException("Photo illisible : choisissez une image JPEG ou PNG");
        }
        String png = Base64.getEncoder().encodeToString(
                ImageSure.enPng(ImageSure.reduire(ImageSure.lire(octets, "Photo"), COTE_PHOTO)));
        jdbc.update("""
                insert into pres_employe_photo (employe_id, entreprise_id, photo) values (?, ?, ?)
                on conflict (employe_id) do update set photo = excluded.photo
                """, id, e.getEntrepriseId(), png);
        return new Photo(PREFIXE_PHOTO + png);
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
