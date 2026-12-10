package tg.parcauto.api.examen.bilan;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BulletinServiceTest {

    private static BulletinService.LigneBulletin ligne(long id, String moyenne) {
        return new BulletinService.LigneBulletin(id, "M" + id, "Eleve " + id, List.of(),
                moyenne == null ? null : new BigDecimal(moyenne), null);
    }

    @Test
    void rangAvecExAequoEtSansMoyenne() {
        List<BulletinService.LigneBulletin> classees = BulletinService.classer(List.of(
                ligne(1, "12.50"), ligne(2, "15.00"), ligne(3, "12.50"), ligne(4, null), ligne(5, "09.75")));
        assertThat(classees).extracting(BulletinService.LigneBulletin::rang).containsExactly(2, 1, 2, null, 4);
    }

    @Test
    void appreciations() {
        assertThat(BulletinService.appreciation(new BigDecimal("16"))).isEqualTo("Tres bien");
        assertThat(BulletinService.appreciation(new BigDecimal("15.2"))).isEqualTo("Bien");
        assertThat(BulletinService.appreciation(new BigDecimal("10"))).isEqualTo("Passable");
        assertThat(BulletinService.appreciation(new BigDecimal("7.99"))).isEqualTo("Faible");
        assertThat(BulletinService.appreciation(null)).isEmpty();
    }

    @Test
    void pdfDuBulletinSeGenere() throws Exception {
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(40, 40, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        assertThat(new String(PdfExamen.bulletins(bulletin(null), null), 0, 5)).isEqualTo("%PDF-");
        byte[] avecLogo = PdfExamen.bulletins(bulletin(png.toByteArray()), null);
        assertThat(new String(avecLogo, 0, 5)).isEqualTo("%PDF-");
        assertThat(new String(avecLogo, java.nio.charset.StandardCharsets.ISO_8859_1)).contains("/Subtype/Image");
    }

    private static BulletinService.Bulletin bulletin(byte[] logo) {
        return new BulletinService.Bulletin(1L, "3e A", null, "1er trimestre", "2026-2027",
                "Lycee Demo", "Lome", 2,
                List.of(new BulletinService.MatiereBulletin(10L, "Maths", BigDecimal.valueOf(4))),
                List.of(new BulletinService.LigneBulletin(5L, "E1", "Yawa Agbeko",
                        List.of(new BulletinService.NoteMatiere(10L, new BigDecimal("14.25"), 2, 2)), new BigDecimal("14.25"), 1)),
                List.of(new BulletinService.StatMatiere(10L, new BigDecimal("14.25"), new BigDecimal("14.25"), new BigDecimal("14.25"))),
                new BigDecimal("14.25"), new BigDecimal("14.25"), new BigDecimal("14.25"), logo);
    }

    @Test
    void pdfDuCertificatSeGenere() {
        byte[] pdf = PdfExamen.certificat(new PdfExamen.DonneesCertificat("Ecole", "Lycee Demo", "Certificat de reussite",
                "Yawa Agbeko", "E1", "Dissertation", "Francais", new BigDecimal("17.5"), BigDecimal.valueOf(20), "Excellent",
                java.time.Instant.now(), "ABCDEFGH23", "http://localhost:4300/verifier/ABCDEFGH23"));
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
    }
}
