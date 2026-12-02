package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Almacén cifrado de credenciales del agente remoto y de GitHub.
 *
 * <p>La clave AES vive en Android Keystore (no exportable) y solo se guardan
 * textos cifrados en SharedPreferences. Nunca se escribe una contraseña,
 * passphrase o token en claro en disco ni en logs.</p>
 *
 * <p>El IV se genera manualmente y se guarda junto al texto cifrado. Por eso
 * la clave se crea con {@code setRandomizedEncryptionRequired(false)}: con el
 * valor {@code true}, Android rechaza cualquier IV aportado por la app y el
 * guardado falla con "Could not encrypt the credentials". También se reintenta
 * con AES-128 en equipos que no soportan AES-256 en Keystore.</p>
 */
public final class SecureStore {
    private static final String TAG = "SecureStore";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "cpic_remote_secrets_v2";
    private static final String PREFS = "cpic_remote_secrets";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_LENGTH = 12;

    private final SharedPreferences preferences;
    private final SecureRandom random = new SecureRandom();

    public SecureStore(Context context) {
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static final class SecureStoreException extends Exception {
        public SecureStoreException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public synchronized boolean contains(String name) {
        return name != null && preferences.contains(name);
    }

    public synchronized void put(String name, String value) throws SecureStoreException {
        if (name == null || name.isEmpty() || value == null) {
            return;
        }
        try {
            byte[] payload = encryptWithKeystore(value);
            preferences.edit()
                    .putString(name, Base64.encodeToString(payload, Base64.NO_WRAP))
                    .apply();
        } catch (Exception firstError) {
            // La clave pudo quedar invalidada tras un cambio de bloqueo de
            // pantalla, una restauración o una actualización del Keystore.
            // Se recrea una sola vez y se reintenta el guardado.
            try {
                resetKey();
                byte[] payload = encryptWithKeystore(value);
                preferences.edit()
                        .putString(name, Base64.encodeToString(payload, Base64.NO_WRAP))
                        .apply();
            } catch (Exception secondError) {
                Log.e(TAG, "No se pudo cifrar el secreto", secondError);
                throw new SecureStoreException("No se pudo cifrar el secreto", secondError);
            }
        }
    }

    public synchronized String get(String name) throws SecureStoreException {
        if (name == null) {
            return null;
        }
        String encoded = preferences.getString(name, null);
        if (encoded == null) {
            return null;
        }
        try {
            byte[] payload = Base64.decode(encoded, Base64.NO_WRAP);
            return decryptWithKeystore(payload);
        } catch (Exception error) {
            // La entrada ya no es recuperable (clave invalidada o dato
            // corrupto). Se elimina para que el usuario pueda volver a
            // introducirla sin quedarse atascado.
            preferences.edit().remove(name).apply();
            Log.e(TAG, "No se pudo descifrar el secreto; entrada eliminada", error);
            throw new SecureStoreException("No se pudo descifrar el secreto", error);
        }
    }

    public synchronized boolean remove(String name) {
        return name != null && preferences.edit().remove(name).commit();
    }

    // ──────────────────────────────────────────────────────────────
    //  Cifrado con Android Keystore
    // ──────────────────────────────────────────────────────────────

    private byte[] encryptWithKeystore(String value) throws Exception {
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] cipherText = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));

        byte[] payload = new byte[1 + iv.length + cipherText.length];
        payload[0] = (byte) iv.length;
        System.arraycopy(iv, 0, payload, 1, iv.length);
        System.arraycopy(cipherText, 0, payload, 1 + iv.length, cipherText.length);
        return payload;
    }

    private String decryptWithKeystore(byte[] payload) throws Exception {
        if (payload.length < 2) {
            throw new IllegalArgumentException("Payload vacío");
        }
        int ivLength = payload[0] & 0xff;
        if (ivLength <= 0 || ivLength > payload.length - 1) {
            throw new IllegalArgumentException("IV inválido");
        }
        byte[] iv = new byte[ivLength];
        System.arraycopy(payload, 1, iv, 0, ivLength);
        byte[] cipherText = new byte[payload.length - 1 - ivLength];
        System.arraycopy(payload, 1 + ivLength, cipherText, 0, cipherText.length);

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        if (keyStore.containsAlias(KEY_ALIAS)) {
            Key existing = keyStore.getKey(KEY_ALIAS, null);
            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }
            keyStore.deleteEntry(KEY_ALIAS);
        }
        return generateKey(keyStore);
    }

    private SecretKey generateKey(KeyStore keyStore) throws Exception {
        try {
            return generateKeyWithSize(256);
        } catch (Exception error) {
            Log.w(TAG, "AES-256 no disponible en Keystore; se intenta AES-128", error);
            keyStore.deleteEntry(KEY_ALIAS);
            return generateKeyWithSize(128);
        }
    }

    private SecretKey generateKeyWithSize(int keySize) throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(keySize)
                // El IV se aporta manualmente y se guarda con el ciphertext.
                // Con true, Android lanza InvalidAlgorithmParameterException.
                .setRandomizedEncryptionRequired(false)
                .setUserAuthenticationRequired(false)
                .build());
        return generator.generateKey();
    }

    private void resetKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS);
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Utilidades de cifrado para pruebas JVM
    // ──────────────────────────────────────────────────────────────

    @VisibleForTesting
    static byte[] encryptForTest(@NonNull SecretKey key, @NonNull byte[] iv,
                                 @NonNull String value) throws Exception {
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] cipherText = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        byte[] payload = new byte[1 + iv.length + cipherText.length];
        payload[0] = (byte) iv.length;
        System.arraycopy(iv, 0, payload, 1, iv.length);
        System.arraycopy(cipherText, 0, payload, 1 + iv.length, cipherText.length);
        return payload;
    }

    @VisibleForTesting
    static String decryptForTest(@NonNull SecretKey key, @NonNull byte[] payload)
            throws Exception {
        int ivLength = payload[0] & 0xff;
        byte[] iv = new byte[ivLength];
        System.arraycopy(payload, 1, iv, 0, ivLength);
        byte[] cipherText = new byte[payload.length - 1 - ivLength];
        System.arraycopy(payload, 1 + ivLength, cipherText, 0, cipherText.length);
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
    }
}
