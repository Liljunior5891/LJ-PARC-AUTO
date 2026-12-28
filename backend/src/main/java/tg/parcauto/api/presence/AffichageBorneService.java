package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.restauration.qr.CodeQr;

import java.time.Instant;

/**
 * Ce que la borne recoit : son jeton a l'appairage, puis le code QR du moment.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AffichageBorneService {

    private final BornePresenceRepository bornes;
    private final SecuritePresence securite;

    public record Appairage(String jeton, String lieu, String borne) {
    }

    /** La tablette echange le code a 6 chiffres contre son jeton, remis une seule fois. */
    public Appairage appairer(Long borneId) {
        BornePresence b = bornes.findById(borneId).orElseThrow(() -> new BusinessException("Borne introuvable"));
        String jeton = securite.jetonAleatoire();
        b.setJetonEmpreinte(SecuritePresence.sha256(jeton));
        b.setCodeAppairage(null);
        b.setCodeExpireLe(null);
        b.setAppaireeLe(Instant.now());
        b.setDernierContact(Instant.now());
        bornes.flush();
        return new Appairage(jeton, b.getLieu().getNom(), b.getNom());
    }

    public record QrBorne(String lieu, String borne, String entreprise, String adresse, String svg, int secondesRestantes) {
    }

    /** Code QR du moment, affiche par la borne ; {@code base} est l'adresse de l'application vue par la tablette. */
    public QrBorne qr(Long borneId, String base, String entreprise) {
        BornePresence b = bornes.findById(borneId).orElseThrow(() -> new BusinessException("Borne introuvable"));
        b.setDernierContact(Instant.now());
        String adresse = joignable(base).replaceAll("/+$", "") + "/pointage/" + b.getLieu().getJetonPublic()
                + "?c=" + securite.codeCourant(b.getLieu().getSecretQr());
        return new QrBorne(b.getLieu().getNom(), b.getNom(), entreprise, adresse, CodeQr.svg(adresse),
                SecuritePresence.secondesRestantes());
    }

    /**
     * Une borne ouverte en « localhost » produirait un code QR qu'aucun telephone
     * ne peut ouvrir : on remplace alors l'hote par l'adresse du serveur sur le
     * reseau local (l'application et l'API tournent sur la meme machine).
     */
    static String joignable(String base) {
        try {
            java.net.URI uri = java.net.URI.create(base.trim());
            String hote = uri.getHost();
            if (hote == null || !(hote.equals("localhost") || hote.startsWith("127.") || hote.equals("[::1]") || hote.equals("::1"))) {
                return base;
            }
            String ip = adresseReseau();
            if (ip == null) {
                return base;
            }
            return new java.net.URI(uri.getScheme(), null, ip, uri.getPort(), uri.getPath(), null, null).toString();
        } catch (Exception e) {
            return base;
        }
    }

    /** Premiere adresse IPv4 privee d'une interface active (Wi-Fi ou Ethernet), hors interfaces virtuelles. */
    private static String adresseReseau() throws java.net.SocketException {
        String secours = null;
        for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                continue;
            }
            String nom = (ni.getName() + " " + ni.getDisplayName()).toLowerCase();
            boolean virtuelle = nom.contains("vmware") || nom.contains("virtualbox") || nom.contains("hyper-v")
                    || nom.contains("vethernet") || nom.contains("docker") || nom.contains("wsl");
            for (java.net.InetAddress a : java.util.Collections.list(ni.getInetAddresses())) {
                if (a instanceof java.net.Inet4Address && a.isSiteLocalAddress()) {
                    if (!virtuelle) {
                        return a.getHostAddress();
                    }
                    if (secours == null) {
                        secours = a.getHostAddress();
                    }
                }
            }
        }
        return secours;
    }
}
