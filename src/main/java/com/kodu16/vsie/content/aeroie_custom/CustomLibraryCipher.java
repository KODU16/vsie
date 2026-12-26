package com.kodu16.vsie.content.aeroie_custom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Authenticated portable storage. The game includes the format key for offline use. */
final class CustomLibraryCipher {
    static final int OVERHEAD = 28;
    private static final int NONCE_BYTES = 12;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final SecretKeySpec KEY = new SecretKeySpec(HexFormat.of().parseHex(
            "a4a5b12f608518f4a6908c61a684576c093b026a2758019032693f84ca2afd37"), "AES");

    private CustomLibraryCipher() { }

    static byte[] encrypt(byte[] data, String context) throws IOException {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        byte[] output = new byte[data.length + OVERHEAD];
        System.arraycopy(nonce, 0, output, 0, NONCE_BYTES);
        try {
            cipher(Cipher.ENCRYPT_MODE, nonce, context).doFinal(data, 0, data.length, output, NONCE_BYTES);
            return output;
        } catch (GeneralSecurityException ex) {
            throw new IOException("Cannot encrypt AeroIE library entry", ex);
        }
    }

    static byte[] decrypt(byte[] data, String context) throws IOException {
        if (data.length < OVERHEAD) throw new IOException("Incomplete encrypted AeroIE library entry");
        try {
            return cipher(Cipher.DECRYPT_MODE, data, context).doFinal(data, NONCE_BYTES, data.length - NONCE_BYTES);
        } catch (GeneralSecurityException ex) {
            throw new IOException("AeroIE library entry authentication failed", ex);
        }
    }

    private static Cipher cipher(int mode, byte[] nonce, String context) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, KEY, new GCMParameterSpec(128, nonce, 0, NONCE_BYTES));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
