package tg.parcauto.api.examen.certificat;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.common.LimiteurRequetes;

import java.time.Duration;

/**
 * Page publique de verification d'un certificat (lien du QR imprime). Sans compte :
 * le nombre de verifications par adresse est limite pour empecher de deviner des codes.
 */
@RestController
@RequestMapping("/api/public/certificats")
@RequiredArgsConstructor
@Tag(name = "Examen - verification des certificats")
public class VerificationCertificatController {

    private final CertificatService service;
    private final LimiteurRequetes limiteur;

    @GetMapping("/{code}")
    @Operation(summary = "Verifie un certificat d'apres son code")
    public CertificatService.Verification verifier(@PathVariable String code, HttpServletRequest requete) {
        limiteur.exiger("certificat-verif:" + requete.getRemoteAddr(), 30, Duration.ofMinutes(5),
                "Trop de verifications : patientez quelques minutes");
        return service.verifier(code);
    }
}
