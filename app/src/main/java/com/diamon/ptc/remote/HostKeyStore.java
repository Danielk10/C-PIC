package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Base de datos de claves de host SSH (modelo trust-on-first-use).
 *
 * <p>La primera conexión devuelve {@link #STATUS_UNKNOWN} junto con la huella
 * SHA-256 para que la app la muestre y el usuario decida. Si la clave cambia
 * después, se devuelve {@link #STATUS_CHANGED} y la conexión se rechaza: eso
 * evita un ataque de intermediario silencioso.
 */
public final class HostKeyStore {
    private static final String TAG = "HostKeyStore";
    private static final String PREFS = "cpic_remote_hostkeys";

    public static final int STATUS_OK = 0;
    public static final int STATUS_UNKNOWN = 1;
    public static final int STATUS_CHANGED = 2;

    public static final class Decision {
        public final int status;
        public final String fingerprint;

        Decision(int status, String fingerprint) {
            this.status = status;
            this.fingerprint = fingerprint;
        }
    }

    private final SharedPreferences preferences;

    public HostKeyStore(Context context) {
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public Decision check(String host, int port, byte[] key) {
        String entryKey = entryKey(host, port);
        String stored = preferences.getString(entryKey, null);
        String fingerprint = fingerprint(key);
        if (stored == null) {
            return new Decision(STATUS_UNKNOWN, fingerprint);
        }
        if (stored.equals(fingerprint)) {
            return new Decision(STATUS_OK, fingerprint);
        }
        return new Decision(STATUS_CHANGED, fingerprint);
    }

    public void trust(String host, int port, String fingerprint) {
        preferences.edit().putString(entryKey(host, port), fingerprint).apply();
    }

    public void forget(String host, int port) {
        preferences.edit().remove(entryKey(host, port)).apply();
    }

    public List<String> knownHosts() {
        List<String> hosts = new ArrayList<>();
        for (String key : preferences.getAll().keySet()) {
            hosts.add(key);
        }
        return hosts;
    }

    private static String entryKey(String host, int port) {
        return host + ":" + port;
    }

    public static String fingerprint(byte[] key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key);
            // Formato OpenSSH: SHA256:<base64 sin relleno>
            String encoded = Base64.encodeToString(digest, Base64.NO_WRAP | Base64.NO_PADDING);
            return "SHA256:" + encoded;
        } catch (Exception error) {
            Log.e(TAG, "No se pudo calcular la huella", error);
            return "SHA256:desconocida";
        }
    }
}
