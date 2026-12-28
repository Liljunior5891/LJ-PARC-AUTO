package tg.parcauto.api.presence;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.time.Duration;
import java.time.Instant;

/**
 * Bornes de pointage et leur code d'appairage.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BornePresenceService {

    private static final Duration VALIDITE_CODE_APPAIRAGE = Duration.ofMinutes(15);

    private final BornePresenceRepository bornes;
    private final SecuritePresence securite;
    private final LieuPresenceService lieuxPresence;

    public record BorneRequete(@NotNull Long lieuId, @NotBlank @Size(max = 80) String nom) {
    }

    /** Nouvelle borne : un code a 6 chiffres, valable 15 minutes, a saisir sur la tablette. */
    public LieuPresenceService.BorneReponse creerBorne(BorneRequete r) {
        BornePresence b = new BornePresence();
        b.setLieu(lieuxPresence.chargerLieu(r.lieuId()));
        b.setNom(r.nom().trim());
        nouveauCode(b);
        bornes.saveAndFlush(b);
        return lieuxPresence.borneReponse(b);
    }

    /** Re-appairer une borne (tablette changee, jeton perdu) : l'ancienne tablette est deconnectee. */
    public LieuPresenceService.BorneReponse reappairer(Long id) {
        BornePresence b = chargerBorne(id);
        b.setJetonEmpreinte(null);
        b.setAppaireeLe(null);
        nouveauCode(b);
        bornes.flush();
        return lieuxPresence.borneReponse(b);
    }

    public LieuPresenceService.BorneReponse basculerBorne(Long id) {
        BornePresence b = chargerBorne(id);
        b.setActif(!b.isActif());
        if (!b.isActif()) {
            b.setJetonEmpreinte(null);
            b.setAppaireeLe(null);
            b.setCodeAppairage(null);
        }
        return lieuxPresence.borneReponse(b);
    }

    private void nouveauCode(BornePresence b) {
        b.setCodeAppairage(securite.codeAppairage());
        b.setCodeExpireLe(Instant.now().plus(VALIDITE_CODE_APPAIRAGE));
    }

    private BornePresence chargerBorne(Long id) {
        return bornes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Borne", id));
    }
}
