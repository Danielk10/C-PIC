package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.security.SecureRandom;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * Valida el sobre AES/GCM que usa {@link SecureStore}: IV manual de 12 bytes,
 * tag de 128 bits y almacenamiento del IV junto al texto cifrado. Android
 * Keystore no existe en la JVM, por eso la prueba usa una clave AES de
 * software equivalente.
 */
public class SecureStoreTest {

    private static SecretKey aesKey() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        return generator.generateKey();
    }

    private static byte[] randomIv() {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        return iv;
    }

    @Test
    public void encryptsAndDecryptsWithManualIv() throws Exception {
        SecretKey key = aesKey();
        String secret = "ghp_token_de_prueba_1234567890";
        byte[] payload = SecureStore.encryptForTest(key, randomIv(), secret);

        assertEquals(secret, SecureStore.decryptForTest(key, payload));
    }

    @Test
    public void usesTwelveByteIvInTheEnvelope() throws Exception {
        SecretKey key = aesKey();
        byte[] iv = randomIv();
        byte[] payload = SecureStore.encryptForTest(key, iv, "secreto");

        assertEquals(12, payload[0] & 0xff);
        assertEquals(12, iv.length);
    }

    @Test
    public void rejectsTamperedCiphertext() throws Exception {
        SecretKey key = aesKey();
        byte[] payload = SecureStore.encryptForTest(key, randomIv(), "secreto");
        payload[payload.length - 1] ^= 0x01;

        assertThrows(Exception.class, () -> SecureStore.decryptForTest(key, payload));
    }
}
