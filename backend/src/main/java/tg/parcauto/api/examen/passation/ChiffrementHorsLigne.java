package tg.parcauto.api.examen.passation;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Chiffrement du sujet telecharge a l'avance, le meme que celui du navigateur (WebCrypto) :
 * cle AES-256 derivee du code de depart par PBKDF2-SHA256, AES-GCM (vecteur de 12 octets en tete),
 * signatures HMAC-SHA256. Les codes (10 caracteres sans ambiguite) resistent a la force brute
 * grace aux {@value #ITERATIONS} iterations : un sujet telecharge la veille ne s'ouvre pas sans le code.
 */
public final class ChiffrementHorsLigne {

    static final int ITERATIONS = 100_000;
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom HASARD = new SecureRandom();

    private ChiffrementHorsLigne() {
    }

    /** Code de 10 caracteres lisibles a voix haute (ni O/0, ni I/1). */
    static String code() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            s.append(ALPHABET.charAt(HASARD.nextInt(ALPHABET.length())));
        }
        return s.toString();
    }

    /** Code tel que saisi (tirets, espaces, minuscules) remis en forme. */
    static String normaliser(String saisi) {
        return saisi == null ? "" : saisi.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static byte[] aleatoire(int octets) {
        byte[] b = new byte[octets];
        HASARD.nextBytes(b);
        return b;
    }

    static byte[] deriver(String code, byte[] sel) {
        try {
            PBEKeySpec spec = new PBEKeySpec(normaliser(code).toCharArray(), sel, ITERATIONS, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Vecteur (12 octets) suivi du texte chiffre et de son etiquette, comme l'attend WebCrypto. */
    static byte[] chiffrer(byte[] cle, byte[] clair) {
        try {
            byte[] iv = aleatoire(12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cle, "AES"), new GCMParameterSpec(128, iv));
            byte[] chiffre = c.doFinal(clair);
            byte[] sortie = new byte[iv.length + chiffre.length];
            System.arraycopy(iv, 0, sortie, 0, iv.length);
            System.arraycopy(chiffre, 0, sortie, iv.length, chiffre.length);
            return sortie;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] dechiffrer(byte[] cle, byte[] donnees) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cle, "AES"), new GCMParameterSpec(128, donnees, 0, 12));
        return c.doFinal(donnees, 12, donnees.length - 12);
    }

    static String signer(byte[] cle, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cle, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Comparaison en temps constant d'une signature recue. */
    static boolean signatureValide(byte[] cle, String message, String recue) {
        return recue != null && MessageDigest.isEqual(signer(cle, message).getBytes(StandardCharsets.US_ASCII),
                recue.getBytes(StandardCharsets.US_ASCII));
    }

    static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    static byte[] deB64(String s) {
        return Base64.getDecoder().decode(s);
    }
}
