package tg.parcauto.api.examen.certificat;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.bilan.BulletinService;
import tg.parcauto.api.examen.bilan.PdfExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Certificats de reussite. A la publication des notes d'un examen qui en delivre,
 * chaque copie dont la note atteint le seuil recoit un certificat (code unique,
 * QR vers la page publique de verification). Retirer la publication les revoque ;
 * une nouvelle publication les remet a jour.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CertificatService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final CertificatRepository certificats;
    private final CopieRepository copies;
    private final EleveRepository eleves;
    private final ExamenService fichesExamen;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final JdbcTemplate jdbc;
    private final SecureRandom hasard = new SecureRandom();

    @Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    public record CertificatVue(Long id, Long copieId, String eleve, String matricule, BigDecimal note, String code,
                                Instant delivreLe, boolean revoque) {
    }

    public record Verification(boolean valide, boolean revoque, String candidat, String examen, String matiere,
                               String etablissement, String organisation, BigDecimal note, BigDecimal noteSur,
                               String mention, Instant delivreLe, String code) {
    }

    /** Apres publication des notes : delivre, met a jour ou revoque selon la note et le seuil. */
    public int delivrer(Examen x) {
        Map<Long, Certificat> existants = certificats.findByExamenId(x.getId()).stream()
                .collect(Collectors.toMap(Certificat::getCopieId, Function.identity()));
        int delivres = 0;
        for (Copie c : copies.findByExamenId(x.getId())) {
            boolean merite = x.isCertificat() && x.isNotesPubliees() && c.getStatut() == StatutCopie.REMISE
                    && c.getNote() != null && (x.getSeuilCertificat() == null || c.getNote().compareTo(x.getSeuilCertificat()) >= 0);
            Certificat k = existants.get(c.getId());
            if (k == null && merite) {
                k = new Certificat();
                k.setExamenId(x.getId());
                k.setCopieId(c.getId());
                k.setEleveId(c.getEleveId());
                k.setCode(nouveauCode());
                k.setDelivreLe(Instant.now());
            }
            if (k != null) {
                if (merite && k.isRevoque()) {
                    k.setDelivreLe(Instant.now());
                }
                k.setRevoque(!merite);
                k.setNote(c.getNote() == null ? BigDecimal.ZERO : c.getNote());
                certificats.save(k);
                if (merite) {
                    delivres++;
                }
            }
        }
        return delivres;
    }

    /** Publication retiree : les certificats de l'examen ne sont plus valables. */
    public void revoquer(Long examenId) {
        certificats.findByExamenId(examenId).forEach(k -> k.setRevoque(true));
    }

    @Transactional(readOnly = true)
    public List<CertificatVue> liste(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        if (!perimetre.arbitre(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Reserve a l'administrateur et au prof de l'examen");
        }
        List<Certificat> liste = certificats.findByExamenId(examenId);
        Map<Long, Eleve> parId = eleves.findAllById(liste.stream().map(Certificat::getEleveId).toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
        return liste.stream().map(k -> {
            Eleve e = parId.get(k.getEleveId());
            return new CertificatVue(k.getId(), k.getCopieId(), e == null ? "?" : e.nomComplet(),
                    e == null ? "" : e.getMatricule(), k.getNote(), k.getCode(), k.getDelivreLe(), k.isRevoque());
        }).sorted(Comparator.comparing(CertificatVue::eleve)).toList();
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Long certificatId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Certificat k = certificats.findById(certificatId).orElseThrow(() -> ResourceNotFoundException.of("Certificat", certificatId));
        Examen x = fichesExamen.examen(k.getExamenId());
        if (!perimetre.arbitre(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Reserve a l'administrateur et au prof de l'examen");
        }
        return rendre(k, x);
    }

    /** Certificat de l'eleve connecte, pour sa copie. */
    @Transactional(readOnly = true)
    public byte[] pdfEleve(Long eleveId, Long copieId) {
        Certificat k = certificats.findByCopieId(copieId).filter(z -> z.getEleveId().equals(eleveId))
                .orElseThrow(() -> new ResourceNotFoundException("Pas de certificat pour cette copie"));
        if (k.isRevoque()) {
            throw new BusinessException("Ce certificat n'est plus valable");
        }
        return rendre(k, fichesExamen.examen(k.getExamenId()));
    }

    private byte[] rendre(Certificat k, Examen x) {
        Eleve e = eleves.findById(k.getEleveId()).orElseThrow();
        String etab = structure.etablissement(x.getEtablissementId()).getNom();
        String organisation = jdbc.query("select nom from entreprise where id = ?", rs -> rs.next() ? rs.getString(1) : null,
                x.getEntrepriseId());
        return PdfExamen.certificat(new PdfExamen.DonneesCertificat(organisation, etab, intitule(x), e.nomComplet(),
                e.getMatricule(), x.getTitre(), structure.matiere(x.getMatiereId()).getNom(), k.getNote(), x.getNoteSur(),
                mention(k.getNote(), x.getNoteSur()), k.getDelivreLe(), k.getCode(), lien(k.getCode())));
    }

    /**
     * Verification publique d'un code (sans entreprise connue : lecture SQL directe).
     * Ne revele que ce qui est imprime sur le certificat.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Verification verifier(String code) {
        String saisi = code == null ? "" : code.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
        if (!saisi.matches("^[A-Z0-9]{6,16}$")) {
            throw new ResourceNotFoundException("Certificat inconnu");
        }
        List<Verification> trouves = jdbc.query("""
                        select k.revoque, k.note, k.delivre_le, k.code, x.titre, x.note_sur, x.intitule_certificat,
                               m.nom as matiere, t.nom as etablissement, en.nom as organisation,
                               coalesce(e.prenom || ' ', '') || e.nom as candidat
                        from exa_certificat k
                        join exa_examen x on x.id = k.examen_id
                        join exa_matiere m on m.id = x.matiere_id
                        join exa_etablissement t on t.id = x.etablissement_id
                        join entreprise en on en.id = k.entreprise_id
                        join exa_eleve e on e.id = k.eleve_id
                        where k.code = ?
                        """,
                (rs, i) -> {
                    boolean revoque = rs.getBoolean("revoque");
                    BigDecimal note = rs.getBigDecimal("note");
                    BigDecimal sur = rs.getBigDecimal("note_sur");
                    return new Verification(!revoque, revoque, rs.getString("candidat"), rs.getString("titre"),
                            rs.getString("matiere"), rs.getString("etablissement"), rs.getString("organisation"),
                            revoque ? null : note, sur, revoque ? null : mention(note, sur),
                            rs.getTimestamp("delivre_le").toInstant(), rs.getString("code"));
                }, saisi);
        if (trouves.isEmpty()) {
            throw new ResourceNotFoundException("Certificat inconnu : verifiez le code");
        }
        return trouves.get(0);
    }

    private static String intitule(Examen x) {
        return x.getIntituleCertificat() == null ? "Certificat de reussite" : x.getIntituleCertificat();
    }

    static String mention(BigDecimal note, BigDecimal sur) {
        if (note == null || sur == null || sur.signum() == 0) {
            return null;
        }
        String m = BulletinService.appreciation(note.multiply(BigDecimal.valueOf(20)).divide(sur, 2, RoundingMode.HALF_UP));
        return m.equals("Faible") || m.equals("Insuffisant") ? null : m;
    }

    private String lien(String code) {
        return urlApplication.replaceAll("/+$", "") + "/verifier/" + code;
    }

    private String nouveauCode() {
        for (int essai = 0; essai < 30; essai++) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                s.append(ALPHABET.charAt(hasard.nextInt(ALPHABET.length())));
            }
            if (!certificats.existsByCode(s.toString())) {
                return s.toString();
            }
        }
        throw new IllegalStateException("Code de certificat introuvable");
    }
}
