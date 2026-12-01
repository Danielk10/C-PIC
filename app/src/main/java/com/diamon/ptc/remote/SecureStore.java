package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Almacén cifrado de credenciales del agente remoto.
 *
 * <p>La clave AES-256 vive en Android Keystore (no exportable) y solo se
 * guardan textos cifrados en SharedPreferences. Nunca se escribe una
 * contraseña, passphrase o token en claro en disco ni en logs, tal como exige
 * la política de Play para credenciales de usuario.
 */
public final class SecureStore {
    private static final String TAG = "SecureStore";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "cpic_remote_secrets_v1";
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
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));

            byte[] payload = new byte[1 + iv.length + cipherText.length];
            payload[0] = (byte) iv.length;
            System.arraycopy(iv, 0, payload, 1, iv.length);
            System.arraycopy(cipherText, 0, payload, 1 + iv.length, cipherText.length);

            preferences.edit()
                    .putString(name, Base64.encodeToString(payload, Base64.NO_WRAP))
                    .apply();
        } catch (Exception error) {
            Log.e(TAG, "No se pudo cifrar el secreto", error);
            throw new SecureStoreException("No se pudo cifrar el secreto", error);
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
            int ivLength = payload[0] & 0xff;
            if (ivLength <= 0 || ivLength > payload.length - 1) {
                throw new IllegalArgumentException("IV inválido");
            }
            byte[] iv = new byte[ivLength];
            System.arraycopy(payload, 1, iv, 0, ivLength);
            byte[] cipherText = new byte[payload.length - 1 - ivLength];
            System.arraycopy(payload, 1 + ivLength, cipherText, 0, cipherText.length);

            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (Exception error) {
            Log.e(TAG, "No se pudo descifrar el secreto", error);
            throw new SecureStoreException("No se pudo descifrar el secreto", error);
        }
    }

    public synchronized boolean remove(String name) {
        return name != null && preferences.edit().remove(name).commit();
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        if (!keyStore.containsAlias(KEY_ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .setUserAuthenticationRequired(false)
                    .build());
            generator.generateKey();
        }

        return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
    }
}
