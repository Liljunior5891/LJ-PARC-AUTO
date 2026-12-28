package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

/**
 * Journal de la copie : sorties d'ecran, incidents et gestes du surveillant.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class IncidentCopieService {

    private final IncidentCopieRepository incidents;

    void noter(Copie c, String cle, String type, Instant le, String detail) {
        if (incidents.existsByCopieIdAndCle(c.getId(), cle)) {
            return;
        }
        IncidentCopie i = new IncidentCopie();
        i.setCopieId(c.getId());
        i.setCle(cle);
        i.setType(type);
        i.setSurvenuLe(le);
        i.setDetail(detail == null ? null : detail.substring(0, Math.min(255, detail.length())));
        incidents.save(i);
    }

    /** Pour la surveillance : journal d'une copie par le serveur (deblocage, temps ajoute). */
    void noterServeur(Copie c, String type, String detail) {
        noter(c, "srv-" + type.toLowerCase(Locale.ROOT) + "-" + System.nanoTime(), type, Instant.now(), detail);
    }
}
