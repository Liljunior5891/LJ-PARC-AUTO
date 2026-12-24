package tg.parcauto.api.pointdevente.restauration.qr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ImageSure;

import java.util.Base64;
import java.util.Locale;
import java.util.Map;

/** Dessin d'un code QR en SVG : net a toutes les tailles d'impression, sans image a stocker. */
public final class CodeQr {

    private CodeQr() {
    }

    /** Cote du carre blanc du logo : environ 5 % de la surface, loin des 30 % que la correction H rattrape. */
    private static final double PART_LOGO = 0.22;

    public static String svg(String contenu) {
        return svg(contenu, null);
    }

    /** Code avec le logo de l'entreprise en son centre ; sans logo (ou logo illisible), le code seul. */
    public static String svg(String contenu, byte[] logo) {
        BitMatrix matrice;
        try {
            // Correction elevee : le code reste lisible tache ou plastifie, et maximale sous un logo.
            matrice = new QRCodeWriter().encode(contenu, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, logo == null ? ErrorCorrectionLevel.Q : ErrorCorrectionLevel.H, EncodeHintType.MARGIN, 2));
        } catch (WriterException e) {
            throw new IllegalArgumentException("Contenu trop long pour un code QR", e);
        }
        int cote = matrice.getWidth();
        StringBuilder chemin = new StringBuilder();
        for (int y = 0; y < cote; y++) {
            for (int x = 0; x < cote; x++) {
                if (matrice.get(x, y)) {
                    chemin.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + cote + " " + cote
                + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>"
                + "<path fill=\"#000\" d=\"" + chemin + "\"/>" + (logo == null ? "" : centre(cote, logo)) + "</svg>";
    }

    private static String centre(int cote, byte[] logo) {
        String image;
        try {
            // Reduit : une feuille de cinquante codes ne porte pas cinquante fois un logo de 500 Ko.
            image = Base64.getEncoder().encodeToString(ImageSure.enPng(ImageSure.reduire(ImageSure.lire(logo, "Le logo"), 240)));
        } catch (BusinessException e) {
            return "";
        }
        double carre = cote * PART_LOGO;
        double dessin = carre * 0.86;
        return String.format(Locale.ROOT, "<rect x=\"%1$.2f\" y=\"%1$.2f\" width=\"%2$.2f\" height=\"%2$.2f\" rx=\"%3$.2f\" fill=\"#fff\"/>"
                        + "<image x=\"%4$.2f\" y=\"%4$.2f\" width=\"%5$.2f\" height=\"%5$.2f\" href=\"data:image/png;base64,%6$s\"/>",
                (cote - carre) / 2, carre, carre * 0.12, (cote - dessin) / 2, dessin, image);
    }
}
