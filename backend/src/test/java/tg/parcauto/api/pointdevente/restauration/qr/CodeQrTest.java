package tg.parcauto.api.pointdevente.restauration.qr;

import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.Decoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.ImageSure;

import java.awt.image.BufferedImage;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class CodeQrTest {

    private static final String ADRESSE = "https://nova.exemple-hotel.tg/t/0123456789abcdef0123456789abcdef";

    @Test
    @DisplayName("Le code reste lisible avec le logo pose en son centre")
    void lisibleSousLeLogo() throws Exception {
        String svg = CodeQr.svg(ADRESSE, ImageSure.enPng(new BufferedImage(600, 300, BufferedImage.TYPE_INT_RGB)));
        assertThat(svg).contains("<image ");

        int cote = (int) nombre(svg, "viewBox=\"0 0 (\\d+)");
        double debut = nombre(svg, "<rect x=\"([\\d.]+)");
        // Le decodeur attend le code sans sa marge de 2 modules ; ce que le logo couvre est efface.
        BitMatrix lu = new BitMatrix(cote - 4);
        Matcher m = Pattern.compile("M(\\d+) (\\d+)h").matcher(svg);
        while (m.find()) {
            int x = Integer.parseInt(m.group(1));
            int y = Integer.parseInt(m.group(2));
            boolean couvert = x + 1 > debut && x < cote - debut && y + 1 > debut && y < cote - debut;
            if (!couvert) {
                lu.set(x - 2, y - 2);
            }
        }
        assertThat(new Decoder().decode(lu).getText()).isEqualTo(ADRESSE);
    }

    @Test
    @DisplayName("Sans logo, ou avec un logo illisible, le code seul")
    void sansLogo() {
        assertThat(CodeQr.svg(ADRESSE)).doesNotContain("<image ");
        assertThat(CodeQr.svg(ADRESSE, new byte[]{1, 2, 3})).doesNotContain("<image ").endsWith("</svg>");
    }

    private static double nombre(String svg, String motif) {
        Matcher m = Pattern.compile(motif).matcher(svg);
        assertThat(m.find()).isTrue();
        return Double.parseDouble(m.group(1));
    }
}
